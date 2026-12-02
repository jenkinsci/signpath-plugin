package io.jenkins.plugins.signpath.ApiIntegration.PipelineConnectorClient;

import dev.failsafe.Failsafe;
import dev.failsafe.FailsafeException;
import dev.failsafe.RetryPolicy;
import dev.failsafe.RetryPolicyBuilder;
import io.jenkins.plugins.signpath.Common.SignPathClientSimpleLogger;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.time.Duration;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

/// Retrying of HTTP requests and polling.
/// This is the only class that uses the retry library (Failsafe): to replace the library, only this class and its tests need to change.
public final class RetryAndPolling {

  /// Status codes of a service that is temporarily unavailable or overloaded
  private static final Set<Integer> TRANSIENT_STATUS_CODES = Set.of(408, 429, 502, 503, 504);
  private static final int MAX_RETRIES = 4;
  private static final Duration INITIAL_RETRY_DELAY = Duration.ofSeconds(1);
  private static final double RETRY_DELAY_FACTOR = 3; // 1s, 3s, 9s, 27s
  private static final Duration MAX_RETRY_DELAY = Duration.ofSeconds(27);

  private RetryAndPolling() {
  }

  /// Executes the request and retries it on IOExceptions and transient status codes until the retries or `maxDuration` are exhausted.
  ///
  /// @return the first response with a non-transient status code, or the last response when giving up;
  ///         the caller must check whether it is successful and close it
  /// @throws IOException the exception of the last attempt, if it failed without a response
  /// @throws InterruptedIOException if the thread was interrupted while waiting for the next attempt
  public static Response executeWithRetries(OkHttpClient httpClient, Request request, Duration maxDuration, BooleanSupplier isCancelled, SignPathClientSimpleLogger logger) throws IOException {
    RetryPolicyBuilder<Response> builder = RetryPolicy.<Response>builder()
      .handle(IOException.class)
      .handleResultIf(response -> TRANSIENT_STATUS_CODES.contains(response.code()))
      .abortIf((response, exception) -> isCancelled.getAsBoolean() || Thread.currentThread().isInterrupted())
      .withBackoff(INITIAL_RETRY_DELAY, MAX_RETRY_DELAY, RETRY_DELAY_FACTOR);

    limitDuration(builder, MAX_RETRIES, INITIAL_RETRY_DELAY, maxDuration);

    RetryPolicy<Response> retryPolicy = builder
      .onFailedAttempt(event -> logger.log(String.format("Request to '%s' failed: %s", request.url(),
        event.getLastException() != null
          ? event.getLastException().toString()
          : String.format("status code %d", event.getLastResult().code()))))
      .onRetry(event -> {
        // the response of the failed attempt is not returned to the caller
        if (event.getLastResult() != null) {
          event.getLastResult().close();
        }
        logger.log(String.format("Retry %d/%d", event.getAttemptCount(), MAX_RETRIES));
      })
      .build();

    try {
      return Failsafe.with(retryPolicy).get(() -> httpClient.newCall(request).execute());
    } catch (FailsafeException e) {
      throw unwrap(e);
    }
  }

  /// Calls `poll` until `isDone` is true for its result or the `timeout` is exceeded; `onWaiting` is called for every other result.
  /// Exceptions thrown by `poll` are not retried.
  ///
  /// @return the last result; `isDone` is false for it if the timeout was exceeded
  /// @throws CancellationException if the thread was interrupted while waiting
  public static <T> T pollUntil(Supplier<T> poll, Predicate<T> isDone, Duration interval, Duration timeout, Consumer<T> onWaiting) {
    RetryPolicyBuilder<T> builder = RetryPolicy.<T>builder()
      .handleResultIf(result -> !isDone.test(result))
      .abortOn(Exception.class)
      .abortIf(result -> Thread.currentThread().isInterrupted())
      .withDelay(interval);

    limitDuration(builder, -1, interval, timeout);

    RetryPolicy<T> retryPolicy = builder
      .onFailedAttempt(event -> onWaiting.accept(event.getLastResult()))
      .build();

    try {
      return Failsafe.with(retryPolicy).get(poll::get);
    } catch (FailsafeException e) {
      throw cancellation(e.getCause());
    }
  }

  /// Failsafe shortens the last delay to the remaining time, so the last attempt happens when `maxDuration` is reached.
  /// It rejects a `maxDuration` that is not longer than the (first) delay: there is no time for a retry then.
  private static void limitDuration(RetryPolicyBuilder<?> builder, int maxRetries, Duration firstDelay, Duration maxDuration) {
    if (maxDuration.compareTo(firstDelay) > 0) {
      builder.withMaxRetries(maxRetries).withMaxDuration(maxDuration);
    } else {
      builder.withMaxRetries(0);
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
    if (cause instanceof InterruptedException) {
      Thread.currentThread().interrupt();
    }

    CancellationException cancellation = new CancellationException("Interrupted while waiting for the next attempt");
    cancellation.initCause(cause);
    return cancellation;
  }
}
