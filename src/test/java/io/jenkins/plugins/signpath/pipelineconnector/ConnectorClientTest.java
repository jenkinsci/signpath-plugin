package io.jenkins.plugins.signpath.pipelineconnector;

import com.github.tomakehurst.wiremock.junit.WireMockRule;
import com.github.tomakehurst.wiremock.verification.LoggedRequest;
import io.jenkins.plugins.signpath.SubmitSigningRequestStepInput;
import io.jenkins.plugins.signpath.common.TemporaryFile;
import io.jenkins.plugins.signpath.exceptions.ConnectorException;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.PrintStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

public class ConnectorClientTest {

    private static final String ENDPOINT_SLUG = "JenkinsOnPrem";
    private static final UUID ORG_ID = UUID.fromString("11111111-2222-3333-4444-555555555555");
    private static final UUID SIGNING_REQUEST_ID = UUID.fromString("66666666-7777-8888-9999-000000000000");
    private static final String API_TOKEN = "api-token";
    private static final String SIGNING_REQUEST_WEB_URL = "https://app.signpath.io/SigningRequests/" + SIGNING_REQUEST_ID;

    private static final String SIGNING_REQUESTS_PATH = "/Jenkins/JenkinsOnPrem/" + ORG_ID + "/SigningRequests";
    private static final String SIGNING_REQUEST_PATH = SIGNING_REQUESTS_PATH + "/" + SIGNING_REQUEST_ID;

    private static final String CONNECTOR_SUBMIT_JSON = "{\n"
            + "    \"signingRequestId\": \"" + SIGNING_REQUEST_ID + "\",\n"
            + "    \"signingRequestUrl\": \"" + SIGNING_REQUEST_WEB_URL + "\",\n"
            + "    \"logs\": [ { \"level\": \"Information\", \"message\": \"Signing request submitted\" } ],\n"
            + "    \"signPathApiBaseUrl\": \"https://app.signpath.io/Api\",\n"
            + "    \"signPathWebBaseUrl\": \"https://app.signpath.io\"\n"
            + "}";

    @Rule
    public final WireMockRule server = new WireMockRule(wireMockConfig().dynamicPort());

    @Rule
    public final TemporaryFolder temporaryFolder = new TemporaryFolder();

    private final ByteArrayOutputStream log = new ByteArrayOutputStream();
    private ConnectorClient connectorClient;
    private File artifact;

    @Before
    public void setUp() throws IOException {
        // the connector URL without a trailing slash, as configured by most users
        ApiConfiguration apiConfiguration = new ApiConfiguration(
                new URL("http://localhost:" + server.port()), ENDPOINT_SLUG, 600, 300, 600);
        connectorClient = new ConnectorClient(apiConfiguration, API_TOKEN, "test-agent", new PrintStream(log, true, StandardCharsets.UTF_8));

        artifact = temporaryFolder.newFile("artifact.bin");
        Files.write(artifact.toPath(), "artifact content".getBytes(StandardCharsets.UTF_8));
    }

    private static SubmitSigningRequestStepInput submitInput(String inputArtifactRetrievalUrl, Map<String, String> inputArtifactRetrievalHttpHeaders) {
        return new SubmitSigningRequestStepInput(ORG_ID, "credential-id", "project-slug", "ac-slug", "policy-slug",
                "dist/artifact.zip", "submitted from test", null, Collections.singletonMap("param1key", "param1value"),
                false, inputArtifactRetrievalUrl, inputArtifactRetrievalHttpHeaders);
    }

    private SubmitSigningRequestResult submit(SubmitSigningRequestStepInput input) throws ConnectorException {
        return connectorClient.submitSigningRequest(input, "TestFolder/MultibranchProject/main", 42, "dist/artifact.zip.sha256");
    }

    private static String statusJson(String status, boolean isFinalStatus) {
        return String.format("{ \"status\": \"%s\", \"isFinalStatus\": %b, \"webLink\": \"%s\" }", status, isFinalStatus, SIGNING_REQUEST_WEB_URL);
    }

    private LoggedRequest singleRequest(List<LoggedRequest> requests) {
        assertEquals(1, requests.size());
        return requests.get(0);
    }

    private String log() {
        return log.toString(StandardCharsets.UTF_8);
    }

    @Test
    public void submitSigningRequest() throws Exception {
        server.stubFor(post(urlEqualTo(SIGNING_REQUESTS_PATH))
                .willReturn(aResponse().withStatus(201).withBody(CONNECTOR_SUBMIT_JSON)));

        SubmitSigningRequestResult result = submit(submitInput(null, null));

        assertEquals(SIGNING_REQUEST_ID, result.signingRequestId());
        assertEquals(SIGNING_REQUEST_WEB_URL, result.webLink());
        assertTrue(log(), log().contains(String.format("Submitting the signing request to the connector 'http://localhost:%d%s'...", server.port(), SIGNING_REQUESTS_PATH)));
        assertTrue(log(), log().contains("[CONNECTOR] Signing request submitted"));

        LoggedRequest request = singleRequest(server.findAll(postRequestedFor(urlEqualTo(SIGNING_REQUESTS_PATH))));
        assertEquals("Bearer " + API_TOKEN, request.getHeader("Authorization"));
        assertEquals("test-agent", request.getHeader("User-Agent"));

        String body = request.getBodyAsString();
        assertTrue(body, body.contains("\"JobFullName\":\"TestFolder/MultibranchProject/main\""));
        assertTrue(body, body.contains("\"BuildNumber\":42"));
        assertTrue(body, body.contains("\"Sha256ArtifactPath\":\"dist/artifact.zip.sha256\""));
        assertTrue(body, body.contains("\"SignPathProjectSlug\":\"project-slug\""));
        assertTrue(body, body.contains("\"SignPathSigningPolicySlug\":\"policy-slug\""));
        assertTrue(body, body.contains("\"SignPathArtifactConfigurationSlug\":\"ac-slug\""));
        assertTrue(body, body.contains("\"SigningRequestDescription\":\"submitted from test\""));
        assertTrue(body, body.contains("\"Parameters\":[{\"Name\":\"param1key\",\"Value\":\"param1value\"}]"));
        // optional null fields must be omitted
        assertFalse(body, body.contains("InputArtifactRetrievalUrl"));
    }

    @Test
    public void submitSigningRequest_withRetrievalUrl() throws Exception {
        server.stubFor(post(urlEqualTo(SIGNING_REQUESTS_PATH))
                .willReturn(aResponse().withStatus(201).withBody(CONNECTOR_SUBMIT_JSON)));

        submit(submitInput("https://example.com/artifact.zip", Collections.singletonMap("Authorization", "Bearer xyz")));


        String body = singleRequest(server.findAll(postRequestedFor(urlEqualTo(SIGNING_REQUESTS_PATH)))).getBodyAsString();
        assertTrue(body, body.contains("\"InputArtifactRetrievalUrl\":\"https://example.com/artifact.zip\""));
        assertTrue(body, body.contains("\"InputArtifactRetrievalHttpHeaders\":{\"Authorization\":\"Bearer xyz\"}"));
    }

    @Test
    public void submitSigningRequest_withBadRequest_throws() {
        server.stubFor(post(urlEqualTo(SIGNING_REQUESTS_PATH))
                .willReturn(aResponse().withStatus(400).withBody("{\"Error\":\"validation failed\"}")));

        ConnectorException exception = assertThrows(ConnectorException.class, () ->
                submit(submitInput(null, null)));

        assertTrue(exception.getMessage(), exception.getMessage().contains("validation failed"));
    }

    @Test
    public void submitSigningRequest_withoutSigningRequestId_throwsReturnedError() {
        server.stubFor(post(urlEqualTo(SIGNING_REQUESTS_PATH))
                .willReturn(aResponse().withStatus(201).withBody("{\"error\":\"no signing request created\"}")));

        ConnectorException exception = assertThrows(ConnectorException.class, () ->
                submit(submitInput(null, null)));

        assertEquals("Error submitting signing request: no signing request created", exception.getMessage());
    }

    @Test
    public void submitSigningRequest_withConnectorError_throwsTheError() {
        server.stubFor(post(urlEqualTo(SIGNING_REQUESTS_PATH))
                .willReturn(aResponse().withStatus(400).withBody("{\"signingRequestId\":null,\"validationResult\":null,\"signingRequestUrl\":null,"
                        + "\"error\":\"No matching entity was found\\ntraceId: 00-13f2-03\",\"logs\":[]}")));

        ConnectorException exception = assertThrows(ConnectorException.class, () -> submit(submitInput(null, null)));

        assertEquals("Error submitting signing request: SignPath Pipeline Connector API returned status code 400 (Bad Request). "
                + "No matching entity was found\ntraceId: 00-13f2-03", exception.getMessage());
    }

    @Test
    public void submitSigningRequest_withValidationErrors_throwsTheValidationErrors() {
        server.stubFor(post(urlEqualTo(SIGNING_REQUESTS_PATH))
                .willReturn(aResponse().withStatus(400).withBody("{\"error\":\"The signing request is invalid\",\"validationResult\":{\"errors\":["
                        + "{\"error\":\"Unknown project\",\"howToFix\":\"Check the project slug\"},{\"error\":\"Unknown policy\",\"howToFix\":null}]}}")));

        ConnectorException exception = assertThrows(ConnectorException.class, () -> submit(submitInput(null, null)));

        String newLine = System.lineSeparator();
        assertTrue(exception.getMessage(), exception.getMessage().endsWith("The signing request is invalid" + newLine
                + "Validation errors:" + newLine
                + "\t * Unknown project. How to fix: Check the project slug" + newLine
                + "\t * Unknown policy"));
    }

    @Test
    public void submitSigningRequest_withInvalidResponse_throws() {
        server.stubFor(post(urlEqualTo(SIGNING_REQUESTS_PATH))
                .willReturn(aResponse().withStatus(201).withBody("<html>not the connector</html>")));

        ConnectorException exception = assertThrows(ConnectorException.class, () ->
                submit(submitInput(null, null)));

        assertTrue(exception.getMessage(), exception.getMessage().startsWith("Error submitting signing request: Reading the response of the SignPath Pipeline Connector failed"));
    }

    @Test
    public void waitForFinalSigningRequestStatus() throws Exception {
        server.stubFor(get(urlEqualTo(SIGNING_REQUEST_PATH + "/Status"))
                .willReturn(aResponse().withBody(statusJson("Completed", true))));

        connectorClient.waitForFinalSigningRequestStatus(ORG_ID, SIGNING_REQUEST_ID);

        LoggedRequest request = singleRequest(server.findAll(getRequestedFor(urlEqualTo(SIGNING_REQUEST_PATH + "/Status"))));
        assertEquals("Bearer " + API_TOKEN, request.getHeader("Authorization"));
    }

    @Test
    public void waitForFinalSigningRequestStatus_withDeniedRequest_throws() {
        server.stubFor(get(urlEqualTo(SIGNING_REQUEST_PATH + "/Status"))
                .willReturn(aResponse().withBody(statusJson("Denied", true))));

        ConnectorException exception = assertThrows(ConnectorException.class, () ->
                connectorClient.waitForFinalSigningRequestStatus(ORG_ID, SIGNING_REQUEST_ID));

        assertEquals("Signing request was denied", exception.getMessage());
    }

    @Test
    public void waitForFinalSigningRequestStatus_withUnknownFinalStatus_throws() {
        server.stubFor(get(urlEqualTo(SIGNING_REQUEST_PATH + "/Status"))
                .willReturn(aResponse().withBody(statusJson("SomeNewStatus", true))));

        ConnectorException exception = assertThrows(ConnectorException.class, () ->
                connectorClient.waitForFinalSigningRequestStatus(ORG_ID, SIGNING_REQUEST_ID));

        assertEquals("Terminating because of unexpected signing request status: Unknown", exception.getMessage());
    }

    @Test
    public void waitForFinalSigningRequestStatus_withErrorResponse_throwsWithoutPolling() {
        server.stubFor(get(urlEqualTo(SIGNING_REQUEST_PATH + "/Status"))
                .willReturn(aResponse().withStatus(404)));

        ConnectorException exception = assertThrows(ConnectorException.class, () ->
                connectorClient.waitForFinalSigningRequestStatus(ORG_ID, SIGNING_REQUEST_ID));

        assertTrue(exception.getMessage(), exception.getMessage().startsWith("Error getting signing request status: SignPath Pipeline Connector API returned status code 404"));
        singleRequest(server.findAll(getRequestedFor(urlEqualTo(SIGNING_REQUEST_PATH + "/Status"))));
    }

    @Test
    public void uploadUnsignedArtifact() throws Exception {
        server.stubFor(post(urlEqualTo(SIGNING_REQUEST_PATH + "/UnsignedArtifact"))
                .willReturn(aResponse().withStatus(200)));

        connectorClient.uploadUnsignedArtifact(ORG_ID, SIGNING_REQUEST_ID, artifact);

        LoggedRequest request = singleRequest(server.findAll(postRequestedFor(urlEqualTo(SIGNING_REQUEST_PATH + "/UnsignedArtifact"))));
        assertEquals("Bearer " + API_TOKEN, request.getHeader("Authorization"));
        assertEquals("application/octet-stream", request.getHeader("Content-Type"));
        assertArrayEquals(Files.readAllBytes(artifact.toPath()), request.getBody());
    }

    @Test
    public void uploadUnsignedArtifact_withErrorResponse_throws() {
        server.stubFor(post(urlEqualTo(SIGNING_REQUEST_PATH + "/UnsignedArtifact"))
                .willReturn(aResponse().withStatus(400).withBody("{\"Error\":\"upload failed\"}")));

        ConnectorException exception = assertThrows(ConnectorException.class, () ->
                connectorClient.uploadUnsignedArtifact(ORG_ID, SIGNING_REQUEST_ID, artifact));

        assertTrue(exception.getMessage(), exception.getMessage().startsWith("Error uploading unsigned artifact: "));
        assertTrue(exception.getMessage(), exception.getMessage().contains("upload failed"));
        assertNotNull(exception.getCause());
    }

    @Test
    public void uploadUnsignedArtifact_withUnauthorizedResponse_throws() {
        server.stubFor(post(urlEqualTo(SIGNING_REQUEST_PATH + "/UnsignedArtifact"))
                .willReturn(aResponse().withStatus(401)));

        ConnectorException exception = assertThrows(ConnectorException.class, () ->
                connectorClient.uploadUnsignedArtifact(ORG_ID, SIGNING_REQUEST_ID, artifact));

        assertTrue(exception.getMessage(), exception.getMessage().contains("Did you provide the correct API token?"));
    }

    @Test
    public void uploadUnsignedArtifact_withMissingFile_throws() {
        File missingFile = new File(temporaryFolder.getRoot(), "does-not-exist.bin");

        ConnectorException exception = assertThrows(ConnectorException.class, () ->
                connectorClient.uploadUnsignedArtifact(ORG_ID, SIGNING_REQUEST_ID, missingFile));

        assertTrue(exception.getMessage(), exception.getMessage().contains("does not exist"));
    }

    @Test
    public void downloadSignedArtifact() throws Exception {
        byte[] signedArtifact = "signed artifact content".getBytes(StandardCharsets.UTF_8);
        server.stubFor(get(urlEqualTo(SIGNING_REQUEST_PATH + "/SignedArtifact"))
                .willReturn(aResponse().withBody(signedArtifact).withHeader("Content-Type", "application/octet-stream")));

        try (TemporaryFile downloaded = connectorClient.downloadSignedArtifact(ORG_ID, SIGNING_REQUEST_ID)) {
            assertArrayEquals(signedArtifact, Files.readAllBytes(downloaded.getFile().toPath()));
        }
        singleRequest(server.findAll(getRequestedFor(urlEqualTo(SIGNING_REQUEST_PATH + "/SignedArtifact"))));
    }

    @Test(timeout = 10000)
    public void cancel_abortsRunningRequest() throws Exception {
        server.stubFor(get(urlEqualTo(SIGNING_REQUEST_PATH + "/SignedArtifact"))
                .willReturn(aResponse().withBody("signed").withFixedDelay(5000)));

        AtomicReference<Exception> thrown = new AtomicReference<>();
        Thread downloadThread = new Thread(() -> {
            try (TemporaryFile ignored = connectorClient.downloadSignedArtifact(ORG_ID, SIGNING_REQUEST_ID)) {
                thrown.set(null);
            } catch (Exception e) {
                thrown.set(e);
            }
        });
        downloadThread.start();
        while (server.getAllServeEvents().isEmpty()) {
            Thread.sleep(10);
        }

        // like stopping the step: cancel the request and interrupt the thread
        connectorClient.cancel();
        downloadThread.interrupt();
        downloadThread.join();

        assertTrue(String.valueOf(thrown.get()), thrown.get() instanceof ConnectorException);
    }
}
