package io.jenkins.plugins.signpath.ApiIntegration.PipelineConnectorClient;

import com.github.tomakehurst.wiremock.junit.WireMockRule;
import com.github.tomakehurst.wiremock.verification.LoggedRequest;
import io.jenkins.plugins.signpath.ApiIntegration.PipelineConnectorClient.Model.ConnectorSigningRequestStatusResponse;
import io.jenkins.plugins.signpath.ApiIntegration.PipelineConnectorClient.Model.ConnectorSigningRequestSubmitRequest;
import io.jenkins.plugins.signpath.ApiIntegration.PipelineConnectorClient.Model.ConnectorSubmitSigningRequestResponse;
import io.jenkins.plugins.signpath.ApiIntegration.PipelineConnectorClient.Model.ConnectorUserDefinedParameter;
import io.jenkins.plugins.signpath.ApiIntegration.PipelineConnectorClient.Model.SigningRequestStatus;
import io.jenkins.plugins.signpath.SignPathClientLogger;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Collections;
import java.util.List;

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

public class PipelineConnectorClientTest {

    private static final String BUILD_SYSTEM_TYPE = "Jenkins";
    private static final String ENDPOINT_SLUG = "JenkinsOnPrem";
    private static final String ORG_ID = "11111111-2222-3333-4444-555555555555";
    private static final String SIGNING_REQUEST_ID = "66666666-7777-8888-9999-000000000000";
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

    private static final String CONNECTOR_STATUS_JSON = "{\n"
            + "    \"status\": \"" + SigningRequestStatus.Completed + "\",\n"
            + "    \"isFinalStatus\": true,\n"
            + "    \"webLink\": \"" + SIGNING_REQUEST_WEB_URL + "\"\n"
            + "}";

    @Rule
    public final WireMockRule server = new WireMockRule(wireMockConfig().dynamicPort());

    @Rule
    public final TemporaryFolder temporaryFolder = new TemporaryFolder();

    private PipelineConnectorClient connectorClient;
    private File artifact;

    @Before
    public void setUp() throws IOException {
        connectorClient = new PipelineConnectorClient(
                "http://localhost:" + server.port() + "/",
                new SignPathClientLogger(System.out),
                new PipelineConnectorClientSettings(600, 300, 600, 5, "test-agent"));

        artifact = temporaryFolder.newFile("artifact.bin");
        Files.write(artifact.toPath(), "artifact content".getBytes(StandardCharsets.UTF_8));
    }

    private static ConnectorSigningRequestSubmitRequest buildSubmitRequest() {
        ConnectorSigningRequestSubmitRequest request = new ConnectorSigningRequestSubmitRequest();
        request.setJobFullName("TestFolder/MultibranchProject/main");
        request.setBuildNumber(42);
        request.setSha256ArtifactPath("dist/artifact.zip.sha256");
        request.setSignPathProjectSlug("project-slug");
        request.setSignPathSigningPolicySlug("policy-slug");
        request.setSignPathArtifactConfigurationSlug("ac-slug");
        request.setSigningRequestDescription("submitted from test");
        request.setParameters(Collections.singletonList(
                new ConnectorUserDefinedParameter("param1key", "param1value")));
        return request;
    }

    private LoggedRequest singleRequest(List<LoggedRequest> requests) {
        assertEquals(1, requests.size());
        return requests.get(0);
    }

    @Test
    public void submitSigningRequest() {
        server.stubFor(post(urlEqualTo(SIGNING_REQUESTS_PATH))
                .willReturn(aResponse().withStatus(201).withBody(CONNECTOR_SUBMIT_JSON)));

        ConnectorSubmitSigningRequestResponse response = connectorClient.submitSigningRequest(
                API_TOKEN, BUILD_SYSTEM_TYPE, ENDPOINT_SLUG, ORG_ID, buildSubmitRequest());

        assertEquals(SIGNING_REQUEST_ID, response.getSigningRequestId());
        assertEquals(SIGNING_REQUEST_WEB_URL, response.getSigningRequestUrl());
        assertNotNull(response.getLogs());
        assertEquals(1, response.getLogs().size());
        assertEquals("Signing request submitted", response.getLogs().get(0).getMessage());

        LoggedRequest request = singleRequest(server.findAll(postRequestedFor(urlEqualTo(SIGNING_REQUESTS_PATH))));
        assertEquals("Bearer " + API_TOKEN, request.getHeader("Authorization"));

        String body = request.getBodyAsString();
        assertTrue(body, body.contains("\"JobFullName\":\"TestFolder/MultibranchProject/main\""));
        assertTrue(body, body.contains("\"BuildNumber\":42"));
        assertTrue(body, body.contains("\"Sha256ArtifactPath\":\"dist/artifact.zip.sha256\""));
        assertTrue(body, body.contains("\"SignPathProjectSlug\":\"project-slug\""));
        assertTrue(body, body.contains("\"SignPathSigningPolicySlug\":\"policy-slug\""));
        assertTrue(body, body.contains("\"Name\":\"param1key\""));
        assertTrue(body, body.contains("\"Value\":\"param1value\""));
        // optional null fields must be omitted
        assertFalse(body, body.contains("InputArtifactRetrievalUrl"));
    }

    @Test
    public void submitSigningRequest_withRetrievalUrl() {
        server.stubFor(post(urlEqualTo(SIGNING_REQUESTS_PATH))
                .willReturn(aResponse().withStatus(201).withBody(CONNECTOR_SUBMIT_JSON)));

        ConnectorSigningRequestSubmitRequest submitRequest = buildSubmitRequest();
        submitRequest.setInputArtifactRetrievalUrl("https://example.com/artifact.zip");
        submitRequest.setInputArtifactRetrievalHttpHeaders(Collections.singletonMap("Authorization", "Bearer xyz"));

        connectorClient.submitSigningRequest(API_TOKEN, BUILD_SYSTEM_TYPE, ENDPOINT_SLUG, ORG_ID, submitRequest);

        String body = singleRequest(server.findAll(postRequestedFor(urlEqualTo(SIGNING_REQUESTS_PATH)))).getBodyAsString();
        assertTrue(body, body.contains("\"InputArtifactRetrievalUrl\":\"https://example.com/artifact.zip\""));
        assertTrue(body, body.contains("\"InputArtifactRetrievalHttpHeaders\""));
    }

    @Test
    public void submitSigningRequest_withBadRequest_throws() {
        server.stubFor(post(urlEqualTo(SIGNING_REQUESTS_PATH))
                .willReturn(aResponse().withStatus(400).withBody("{\"Error\":\"validation failed\"}")));

        assertThrows(SignPathClientException.class, () ->
                connectorClient.submitSigningRequest(API_TOKEN, BUILD_SYSTEM_TYPE, ENDPOINT_SLUG, ORG_ID, buildSubmitRequest()));
    }

    @Test
    public void getSigningRequestStatus() {
        server.stubFor(get(urlEqualTo(SIGNING_REQUEST_PATH + "/Status"))
                .willReturn(aResponse().withBody(CONNECTOR_STATUS_JSON)));

        ConnectorSigningRequestStatusResponse status = connectorClient.getSigningRequestStatus(
                API_TOKEN, BUILD_SYSTEM_TYPE, ENDPOINT_SLUG, ORG_ID, SIGNING_REQUEST_ID);

        assertEquals(SigningRequestStatus.Completed, status.getStatus());
        assertTrue(status.isFinalStatus());
        assertEquals(SIGNING_REQUEST_WEB_URL, status.getWebLink());

        LoggedRequest request = singleRequest(server.findAll(getRequestedFor(urlEqualTo(SIGNING_REQUEST_PATH + "/Status"))));
        assertEquals("Bearer " + API_TOKEN, request.getHeader("Authorization"));
    }

    @Test
    public void waitForFinalSigningRequestStatus() {
        server.stubFor(get(urlEqualTo(SIGNING_REQUEST_PATH + "/Status"))
                .willReturn(aResponse().withBody(CONNECTOR_STATUS_JSON)));

        ConnectorSigningRequestStatusResponse status = connectorClient.waitForFinalSigningRequestStatus(
                API_TOKEN, BUILD_SYSTEM_TYPE, ENDPOINT_SLUG, ORG_ID, SIGNING_REQUEST_ID);

        assertEquals(SigningRequestStatus.Completed, status.getStatus());
    }

    @Test
    public void uploadUnsignedArtifact() throws IOException {
        server.stubFor(post(urlEqualTo(SIGNING_REQUEST_PATH + "/UnsignedArtifact"))
                .willReturn(aResponse().withStatus(200)));

        connectorClient.uploadUnsignedArtifact(
                API_TOKEN, BUILD_SYSTEM_TYPE, ENDPOINT_SLUG, ORG_ID, SIGNING_REQUEST_ID, artifact);

        LoggedRequest request = singleRequest(server.findAll(postRequestedFor(urlEqualTo(SIGNING_REQUEST_PATH + "/UnsignedArtifact"))));
        assertEquals("Bearer " + API_TOKEN, request.getHeader("Authorization"));
        assertEquals("application/octet-stream", request.getHeader("Content-Type"));
        assertArrayEquals(Files.readAllBytes(artifact.toPath()), request.getBody());
    }

    @Test
    public void uploadUnsignedArtifact_withErrorResponse_throws() {
        server.stubFor(post(urlEqualTo(SIGNING_REQUEST_PATH + "/UnsignedArtifact"))
                .willReturn(aResponse().withStatus(400).withBody("{\"Error\":\"upload failed\"}")));

        SignPathClientException exception = assertThrows(SignPathClientException.class, () ->
                connectorClient.uploadUnsignedArtifact(
                        API_TOKEN, BUILD_SYSTEM_TYPE, ENDPOINT_SLUG, ORG_ID, SIGNING_REQUEST_ID, artifact));

        assertTrue(exception.getMessage(), exception.getMessage().startsWith("Artifact upload error:"));
        assertTrue(exception.getMessage(), exception.getMessage().contains("upload failed"));
        assertNotNull(exception.getCause());
    }

    @Test
    public void uploadUnsignedArtifact_withUnauthorizedResponse_throws() {
        server.stubFor(post(urlEqualTo(SIGNING_REQUEST_PATH + "/UnsignedArtifact"))
                .willReturn(aResponse().withStatus(401)));

        SignPathClientException exception = assertThrows(SignPathClientException.class, () ->
                connectorClient.uploadUnsignedArtifact(
                        API_TOKEN, BUILD_SYSTEM_TYPE, ENDPOINT_SLUG, ORG_ID, SIGNING_REQUEST_ID, artifact));

        assertTrue(exception.getMessage(), exception.getMessage().contains("Did you provide the correct ApiToken?"));
    }

    @Test
    public void uploadUnsignedArtifact_withMissingFile_throws() {
        File missingFile = new File(temporaryFolder.getRoot(), "does-not-exist.bin");

        SignPathClientException exception = assertThrows(SignPathClientException.class, () ->
                connectorClient.uploadUnsignedArtifact(
                        API_TOKEN, BUILD_SYSTEM_TYPE, ENDPOINT_SLUG, ORG_ID, SIGNING_REQUEST_ID, missingFile));

        assertTrue(exception.getMessage(), exception.getMessage().contains("does not exist"));
    }

    @Test
    public void downloadSignedArtifact() throws IOException {
        byte[] signedArtifact = "signed artifact content".getBytes(StandardCharsets.UTF_8);
        server.stubFor(get(urlEqualTo(SIGNING_REQUEST_PATH + "/SignedArtifact"))
                .willReturn(aResponse().withBody(signedArtifact).withHeader("Content-Type", "application/octet-stream")));
        File targetFile = temporaryFolder.newFile("signed.bin");

        connectorClient.downloadSignedArtifact(
                API_TOKEN, BUILD_SYSTEM_TYPE, ENDPOINT_SLUG, ORG_ID, SIGNING_REQUEST_ID, targetFile);

        assertArrayEquals(signedArtifact, Files.readAllBytes(targetFile.toPath()));
        singleRequest(server.findAll(getRequestedFor(urlEqualTo(SIGNING_REQUEST_PATH + "/SignedArtifact"))));
    }
}
