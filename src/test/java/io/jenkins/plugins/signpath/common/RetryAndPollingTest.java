package io.jenkins.plugins.signpath.common;

import com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder;
import com.github.tomakehurst.wiremock.http.Fault;
import com.github.tomakehurst.wiremock.junit.WireMockRule;
import com.github.tomakehurst.wiremock.stubbing.Scenario;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * Specifies the behavior of RetryAndPolling independent of the retry library it uses.
 */
public class RetryAndPollingTest {

    private static final Duration MAX_DURATION = Duration.ofSeconds(60);
    private static final int[] TRANSIENT_STATUS_CODES = {408, 429, 502, 503, 504};

    @Rule
    public final WireMockRule server = new WireMockRule(wireMockConfig().dynamicPort());

    private OkHttpClient httpClient;

    @Before
    public void setUp() {
        // OkHttp's own retries of connection failures would hide the IOExceptions from RetryAndPolling
        httpClient = new OkHttpClient.Builder().readTimeout(Duration.ofSeconds(5)).retryOnConnectionFailure(false).build();
    }

    @Test
    public void executeWithRetries_retriesTransientStatusCodes() throws Exception {
        for (int statusCode : TRANSIENT_STATUS_CODES) {
            server.resetAll();
            stubSequence(aResponse().withStatus(statusCode), aResponse().withStatus(200).withBody("ok"));

            try (Response response = execute(MAX_DURATION)) {
                assertEquals(200, response.code());
                assertEquals("ok", response.body().string());
            }
            assertEquals(2, requestCount());
        }
    }

    @Test
    public void executeWithRetries_returnsNonTransientErrorsWithoutRetrying() throws Exception {
        for (int statusCode : new int[]{400, 401, 404, 500}) {
            server.resetAll();
            stubSequence(aResponse().withStatus(statusCode).withBody("error"), aResponse().withStatus(200));

            try (Response response = execute(MAX_DURATION)) {
                assertEquals(statusCode, response.code());
                assertEquals("error", response.body().string());
            }
            assertEquals(1, requestCount());
        }
    }

    @Test
    public void executeWithRetries_retriesIOExceptions() throws Exception {
        stubSequence(aResponse().withFault(Fault.EMPTY_RESPONSE), aResponse().withStatus(200));

        try (Response response = execute(MAX_DURATION)) {
            assertEquals(200, response.code());
        }
        assertEquals(2, requestCount());
    }

    @Test
    public void executeWithRetries_returnsLastTransientResponseWhenMaxDurationIsExceeded() throws Exception {
        server.stubFor(get(urlEqualTo("/")).willReturn(aResponse().withStatus(503).withBody("unavailable")));

        // attempts after 0s, 1s and 2s (the delay of 3s is shortened to the remaining time);
        // further retries may follow at once if the last attempt started slightly before the max duration
        long start = System.nanoTime();
        try (Response response = execute(Duration.ofSeconds(2))) {
            assertEquals(503, response.code());
            assertEquals("unavailable", response.body().string());
        }
        Duration elapsed = Duration.ofNanos(System.nanoTime() - start);
        assertTrue("requests: " + requestCount(), requestCount() >= 2 && requestCount() <= 5);
        assertTrue("elapsed: " + elapsed, elapsed.compareTo(Duration.ofSeconds(3)) < 0);
    }

    @Test
    public void executeWithRetries_throwsLastIOExceptionWhenRetriesAreExhausted() {
        server.stubFor(get(urlEqualTo("/")).willReturn(aResponse().withFault(Fault.EMPTY_RESPONSE)));

        assertThrows(IOException.class, () -> execute(Duration.ofSeconds(2)));
    }

    @Test
    public void executeWithRetries_rejectsMaxDurationNotLongerThanTheFirstRetryDelay() {
        assertThrows(IllegalArgumentException.class, () -> execute(Duration.ofSeconds(1)));
        assertEquals(0, requestCount());
    }

    @Test
    public void executeWithRetries_doesNotRetryWhenInterrupted() {
        stubSequence(aResponse().withFault(Fault.EMPTY_RESPONSE), aResponse().withStatus(200));

        // like an aborted build, which cancels the running request and interrupts the thread
        Thread.currentThread().interrupt();
        try {
            assertThrows(IOException.class, () -> execute(MAX_DURATION));
        } finally {
            Thread.interrupted();
        }
        assertTrue("requests: " + requestCount(), requestCount() <= 1);
    }

    @Test
    public void executeWithRetries_throwsWhenInterruptedAfterTransientResponse() {
        server.stubFor(get(urlEqualTo("/")).willReturn(aResponse().withStatus(503)));

        // the interrupt is noticed after the attempt, when deciding about the next one
        Thread.currentThread().interrupt();
        try {
            assertThrows(InterruptedIOException.class, () -> execute(MAX_DURATION));
        } finally {
            Thread.interrupted();
        }
        assertTrue("requests: " + requestCount(), requestCount() <= 1);
    }

    @Test(timeout = 5000)
    public void executeWithRetries_stopsWaitingWhenInterrupted() throws Exception {
        server.stubFor(get(urlEqualTo("/")).willReturn(aResponse().withStatus(503)));

        AtomicReference<Exception> thrown = new AtomicReference<>();
        Thread requestThread = new Thread(() -> {
            try (Response ignored = execute(MAX_DURATION)) {
                fail("must not return a response");
            } catch (Exception e) {
                thrown.set(e);
            }
        });

        requestThread.start();
        while (requestCount() < 2) {
            Thread.sleep(10);
        }

        // the thread now waits 3 seconds before the next retry
        requestThread.interrupt();
        requestThread.join();

        assertTrue(String.valueOf(thrown.get()), thrown.get() instanceof InterruptedIOException);
        assertEquals(2, requestCount());
    }

    @Test
    public void executeWithRetries_logsTheDelayBeforeEachRetry() throws Exception {
        stubSequence(aResponse().withStatus(503), aResponse().withStatus(200));
        List<String> log = new ArrayList<>();
        Request request = new Request.Builder().url(server.url("/")).build();

        try (Response ignored = RetryAndPolling.executeWithRetries(httpClient, request, MAX_DURATION, log::add)) {
            assertEquals(List.of("Request to '" + server.url("/") + "' failed: status code 503", "Waiting 1 second before retry 1/4"), log);
        }
    }

    @Test
    public void formatDelay() {
        assertEquals("1 second", RetryAndPolling.formatDelay(Duration.ofSeconds(1)));
        assertEquals("27 seconds", RetryAndPolling.formatDelay(Duration.ofSeconds(27)));
        assertEquals("0.8 seconds", RetryAndPolling.formatDelay(Duration.ofMillis(812)));
    }

    @Test
    public void pollUntil_returnsFirstResultThatIsDone() {
        AtomicInteger calls = new AtomicInteger();
        List<Integer> waitingFor = new ArrayList<>();

        int result = RetryAndPolling.pollUntil(calls::incrementAndGet, r -> r == 3, Duration.ofMillis(10), Duration.ofSeconds(10), waitingFor::add);

        assertEquals(3, result);
        assertEquals(List.of(1, 2), waitingFor);
    }

    @Test
    public void pollUntil_returnsLastResultWhenTimeoutIsExceeded() throws Exception {
        AtomicInteger calls = new AtomicInteger();

        // a poll takes some time, like a request: polls without any delay could repeat many times right before the timeout
        int result = RetryAndPolling.pollUntil(() -> {
            Thread.sleep(2);
            return calls.incrementAndGet();
        }, r -> false, Duration.ofMillis(100), Duration.ofMillis(500), r -> {
        });

        assertEquals(calls.get(), result);
        assertTrue("calls: " + calls.get(), calls.get() >= 4 && calls.get() <= 7);
    }

    @Test
    public void pollUntil_rejectsTimeoutNotLongerThanTheInterval() {
        AtomicInteger calls = new AtomicInteger();

        assertThrows(IllegalArgumentException.class, () -> RetryAndPolling.pollUntil(calls::incrementAndGet, r -> false, Duration.ofSeconds(5), Duration.ofSeconds(5), r -> {
        }));
        assertEquals(0, calls.get());
    }

    @Test
    public void pollUntil_doesNotRetryExceptions() {
        AtomicInteger calls = new AtomicInteger();

        IllegalStateException exception = assertThrows(IllegalStateException.class, () -> RetryAndPolling.pollUntil(
                () -> {
                    calls.incrementAndGet();
                    throw new IllegalStateException("not transient");
                },
                r -> true, Duration.ofMillis(10), Duration.ofSeconds(10), r -> {
                }));

        assertEquals("not transient", exception.getMessage());
        assertEquals(1, calls.get());
    }

    @Test
    public void pollUntil_passesOnCheckedExceptions() {
        IOException exception = assertThrows(IOException.class, () -> RetryAndPolling.pollUntil(
                () -> {
                    throw new IOException("checked");
                },
                r -> true, Duration.ofMillis(10), Duration.ofSeconds(10), r -> {
                }));

        assertEquals("checked", exception.getMessage());
    }

    @Test
    public void pollUntil_throwsWhenInterruptedAfterPoll() {
        AtomicInteger calls = new AtomicInteger();

        // the interrupt is noticed after the poll, when deciding about the next one
        Thread.currentThread().interrupt();
        try {
            assertThrows(CancellationException.class, () -> RetryAndPolling.pollUntil(calls::incrementAndGet, r -> false, Duration.ofSeconds(30), Duration.ofSeconds(60), r -> {
            }));
        } finally {
            Thread.interrupted();
        }
        assertEquals(1, calls.get());
    }

    @Test(timeout = 5000)
    public void pollUntil_stopsWaitingWhenInterrupted() throws Exception {
        AtomicReference<Exception> thrown = new AtomicReference<>();
        AtomicInteger calls = new AtomicInteger();
        Thread pollingThread = new Thread(() -> {
            try {
                RetryAndPolling.pollUntil(calls::incrementAndGet, r -> false, Duration.ofSeconds(30), Duration.ofSeconds(60), r -> {
                });
            } catch (Exception e) {
                thrown.set(e);
            }
        });

        pollingThread.start();
        while (calls.get() == 0) {
            Thread.sleep(10);
        }

        pollingThread.interrupt();
        pollingThread.join();

        assertTrue(String.valueOf(thrown.get()), thrown.get() instanceof CancellationException);
    }

    private void stubSequence(ResponseDefinitionBuilder... responses) {
        for (int i = 0; i < responses.length; i++) {
            server.stubFor(get(urlEqualTo("/"))
                    .inScenario("sequence")
                    .whenScenarioStateIs(i == 0 ? Scenario.STARTED : "response " + i)
                    .willReturn(responses[i])
                    .willSetStateTo("response " + (i + 1)));
        }
    }

    private int requestCount() {
        return server.getAllServeEvents().size();
    }

    private Response execute(Duration maxDuration) throws IOException {
        Request request = new Request.Builder().url(server.url("/")).build();
        return RetryAndPolling.executeWithRetries(httpClient, request, maxDuration, System.out::println);
    }
}
