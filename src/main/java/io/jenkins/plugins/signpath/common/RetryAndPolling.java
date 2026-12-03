package io.jenkins.plugins.signpath.common;

import dev.failsafe.Failsafe;
import dev.failsafe.FailsafeException;
import dev.failsafe.RetryPolicy;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.time.Duration;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.function.Consumer;
import java.util.function.Predicate;

/// Retrying of HTTP requests and polling.
/// This is the only class that uses the retry library (Failsafe): to replace the library, only this class and its tests need to change.
public final class RetryAndPolling {

    /// Status codes of a service that is temporarily unavailable or overloaded
    private static final Set<Integer> TRANSIENT_STATUS_CODES = Set.of(408, 429, 502, 503, 504);
    private static final int MAX_RETRIES = 4;
    private static final Duration INITIAL_RETRY_DELAY = Duration.ofSeconds(1);
    private static final double RETRY_DELAY_FACTOR = 3; // 1s, 3s, 9s, 27s
    private static final Duration MAX_RETRY_DELAY = Duration.ofSeconds(27);

    /// A poll that may throw a checked exception, which is passed on to the caller of `pollUntil`
    @FunctionalInterface
    public interface Poll<T, E extends Exception> {
        T get() throws E;
    }

    private RetryAndPolling() {
    }

    /// Executes the request and retries it on IOExceptions and transient status codes until the retries or `maxDuration` are exhausted
    /// or the thread is interrupted (e.g. when the build is aborted).
    ///
    /// @return the first response with a non-transient status code, or the last response when giving up;
    ///         the caller must check whether it is successful and close it
    /// @throws IOException the exception of the last attempt, if it failed without a response
    /// @throws InterruptedIOException if the thread was interrupted while waiting for the next attempt
    /// @throws IllegalArgumentException if `maxDuration` leaves no time for a retry
    public static Response executeWithRetries(OkHttpClient httpClient, Request request, Duration maxDuration, Consumer<String> log) throws IOException {
        requireLongerThan(maxDuration, INITIAL_RETRY_DELAY, "maxDuration", "first retry delay");

        RetryPolicy<Response> retryPolicy = RetryPolicy.<Response>builder()
                .handle(IOException.class)
                .handleResultIf(response -> TRANSIENT_STATUS_CODES.contains(response.code()))
                .abortIf((response, exception) -> Thread.currentThread().isInterrupted())
                .withBackoff(INITIAL_RETRY_DELAY, MAX_RETRY_DELAY, RETRY_DELAY_FACTOR)
                .withMaxRetries(MAX_RETRIES)
                // the last delay is shortened to the remaining time, so the last attempt happens when maxDuration is reached
                .withMaxDuration(maxDuration)
                .onFailedAttempt(event -> log.accept(String.format("Request to '%s' failed: %s", request.url(),
                        event.getLastException() != null
                                ? event.getLastException().toString()
                                : String.format("status code %d", event.getLastResult().code()))))
                .onRetryScheduled(event -> {
                    // the response of the failed attempt is not returned to the caller
                    if (event.getLastResult() != null) {
                        event.getLastResult().close();
                    }
                    log.accept(String.format("Waiting %s before retry %d/%d", formatDelay(event.getDelay()), event.getAttemptCount(), MAX_RETRIES));
                })
                .build();

        Response response;
        try {
            response = Failsafe.with(retryPolicy).get(() -> httpClient.newCall(request).execute());
        } catch (FailsafeException e) {
            throw unwrap(e);
        }

        // an interrupt between an attempt and the decision about the next one stops the retries without an exception
        if (Thread.currentThread().isInterrupted() && TRANSIENT_STATUS_CODES.contains(response.code())) {
            response.close();
            throw new InterruptedIOException("Interrupted while waiting for the next attempt");
        }

        return response;
    }

    /// Calls `poll` until `isDone` is true for its result or the `timeout` is exceeded; `onWaiting` is called for every other result.
    /// Exceptions thrown by `poll` are not retried but passed on.
    ///
    /// @return the last result; `isDone` is false for it if the timeout was exceeded
    /// @throws CancellationException if the thread was interrupted while waiting
    /// @throws IllegalArgumentException if `timeout` leaves no time for a second poll
    @SuppressWarnings("unchecked")
    public static <T, E extends Exception> T pollUntil(Poll<T, E> poll, Predicate<T> isDone, Duration interval, Duration timeout, Consumer<T> onWaiting) throws E {
        requireLongerThan(timeout, interval, "timeout", "interval");

        RetryPolicy<T> retryPolicy = RetryPolicy.<T>builder()
                .handleResultIf(result -> !isDone.test(result))
                .abortOn(Exception.class)
                .abortIf(result -> Thread.currentThread().isInterrupted())
                .withDelay(interval)
                .withMaxRetries(-1)
                .withMaxDuration(timeout)
                .onFailedAttempt(event -> onWaiting.accept(event.getLastResult()))
                .build();

        T result;
        try {
            result = Failsafe.with(retryPolicy).get(poll::get);
        } catch (FailsafeException e) {
            // Failsafe wraps checked exceptions: the InterruptedException of the delay or the exception of the poll
            if (e.getCause() instanceof InterruptedException) {
                throw cancellation(e.getCause());
            }
            throw (E) e.getCause();
        }

        // an interrupt between a poll and the decision about the next one stops the polling without an exception
        if (Thread.currentThread().isInterrupted() && !isDone.test(result)) {
            throw cancellation(null);
        }

        return result;
    }

    /// e.g. "1 second", "27 seconds" or "0.8 seconds" for a delay that is shortened to the remaining time
    static String formatDelay(Duration delay) {
        long millis = delay.toMillis();
        if (millis == 1000) {
            return "1 second";
        }

        return millis % 1000 == 0
                ? String.format("%d seconds", millis / 1000)
                : String.format(Locale.ROOT, "%.1f seconds", millis / 1000.0);
    }

    private static void requireLongerThan(Duration duration, Duration delay, String durationName, String delayName) {
        if (duration.compareTo(delay) <= 0) {
            throw new IllegalArgumentException(String.format("The %s (%s) must be longer than the %s (%s)", durationName, duration, delayName, delay));
        }
    }

    private static IOException unwrap(FailsafeException e) {
        Throwable cause = e.getCause();
        if (cause instanceof IOException) {
            return (IOException) cause;
        }

        if (cause instanceof InterruptedException) {
            Thread.currentThread().interrupt();
            InterruptedIOException interrupted = new InterruptedIOException("Interrupted while waiting for the next attempt");
            interrupted.initCause(cause);
            return interrupted;
        }

        throw e;
    }

    private static CancellationException cancellation(Throwable cause) {
        Thread.currentThread().interrupt();
        CancellationException cancellation = new CancellationException("Interrupted while waiting for the next attempt");
        cancellation.initCause(cause);
        return cancellation;
    }
}
