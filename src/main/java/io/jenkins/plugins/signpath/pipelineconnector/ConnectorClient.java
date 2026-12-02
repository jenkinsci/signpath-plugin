package io.jenkins.plugins.signpath.pipelineconnector;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.jenkins.plugins.signpath.SubmitSigningRequestStepInput;
import io.jenkins.plugins.signpath.pipelineconnector.dto.ConnectorErrorResponse;
import io.jenkins.plugins.signpath.pipelineconnector.dto.ConnectorLogEntry;
import io.jenkins.plugins.signpath.pipelineconnector.dto.ConnectorSigningRequestStatusResponse;
import io.jenkins.plugins.signpath.pipelineconnector.dto.ConnectorSigningRequestSubmitRequest;
import io.jenkins.plugins.signpath.pipelineconnector.dto.ConnectorSubmitSigningRequestResponse;
import io.jenkins.plugins.signpath.pipelineconnector.dto.ConnectorUserDefinedParameter;
import io.jenkins.plugins.signpath.pipelineconnector.dto.SigningRequestStatus;
import io.jenkins.plugins.signpath.common.RetryAndPolling;
import io.jenkins.plugins.signpath.common.TemporaryFile;
import io.jenkins.plugins.signpath.exceptions.ConnectorException;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PrintStream;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * HTTP client for the Jenkins routes of the SignPath Pipeline Connector (not the SignPath Application API).
 * The connector pulls the artifact and the pipeline/origin data from Jenkins itself and forwards the request to the
 * SignPath Application. Authentication is the SignPath API token only (Bearer).
 */
public class ConnectorClient {

    /// The build system segment of the connector routes, e.g. `POST {connectorUrl}/Jenkins/{endpointSlug}/{organizationId}/SigningRequests`
    private static final String BUILD_SYSTEM_TYPE = "Jenkins";
    private static final MediaType JSON = MediaType.get("application/json; charset=utf-8");
    private static final Duration WAIT_BETWEEN_STATUS_CHECKS = Duration.ofSeconds(5);
    private static final MediaType OCTET_STREAM = MediaType.get("application/octet-stream");
    private static final ObjectMapper objectMapper = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false)
            .configure(DeserializationFeature.READ_UNKNOWN_ENUM_VALUES_USING_DEFAULT_VALUE, true)
            // optional request fields are omitted
            .setDefaultPropertyInclusion(JsonInclude.Include.NON_NULL);

    private final String endpointUrl;
    private final String apiToken;
    private final String userAgent;
    private final PrintStream logger;
    private final OkHttpClient httpClient;
    private final Duration serviceUnavailableTimeout;
    private final Duration waitForCompletionTimeout;

    public ConnectorClient(ApiConfiguration apiConfiguration, String apiToken, String userAgent, PrintStream logger) {
        String connectorUrl = apiConfiguration.getConnectorUrl().toString();
        this.endpointUrl = String.format("%s%s%s/%s/",
                connectorUrl, connectorUrl.endsWith("/") ? "" : "/", BUILD_SYSTEM_TYPE, apiConfiguration.getEndpointSlug());
        this.apiToken = apiToken;
        this.userAgent = userAgent;
        this.logger = logger;
        this.serviceUnavailableTimeout = Duration.ofSeconds(apiConfiguration.getServiceUnavailableTimeoutInSeconds());
        this.waitForCompletionTimeout = Duration.ofSeconds(apiConfiguration.getWaitForCompletionTimeoutInSeconds());

        Duration requestTimeout = Duration.ofSeconds(apiConfiguration.getUploadAndDownloadRequestTimeoutInSeconds());
        this.httpClient = new OkHttpClient.Builder()
                .connectTimeout(requestTimeout)
                .readTimeout(requestTimeout)
                .writeTimeout(requestTimeout)
                .callTimeout(serviceUnavailableTimeout)
                .build();

        logger.println("User agent: " + userAgent);
    }

    /**
     * Submits a signing request. The connector pulls the SHA-256 sidecar from the archived artifacts of the build
     * (identified by the job name, build number and the path of the sidecar) and forwards the request to the SignPath
     * Application.
     *
     * @return the signing request ID and web link to the signing request
     * @throws ConnectorException if the connector rejects the request (e.g. misconfiguration) or cannot be reached
     */
    public SubmitSigningRequestResult submitSigningRequest(SubmitSigningRequestStepInput input, String jobFullName, int buildNumber, String sha256ArtifactPath)
            throws ConnectorException {
        return inContext("submitting signing request", () -> submit(input, jobFullName, buildNumber, sha256ArtifactPath));
    }

    private SubmitSigningRequestResult submit(SubmitSigningRequestStepInput input, String jobFullName, int buildNumber, String sha256ArtifactPath)
            throws ConnectorException {
        String requestJson;
        try {
            requestJson = objectMapper.writeValueAsString(createSubmitRequest(input, jobFullName, buildNumber, sha256ArtifactPath));
        } catch (IOException ex) {
            throw new ConnectorException(String.format("Creating the signing request failed: %s", ex.getMessage()), ex);
        }

        String url = signingRequestsUrl(input.organizationId());
        Request request = createRequestBuilder(url)
                .post(RequestBody.create(requestJson, JSON))
                .build();

        logger.printf("Submitting the signing request to the connector '%s'...%n", url);
        ConnectorSubmitSigningRequestResponse response = readJson(send(request), ConnectorSubmitSigningRequestResponse.class);
        logConnectorLogs(response.getLogs());

        String signingRequestId = response.getSigningRequestId();
        if (signingRequestId == null || signingRequestId.isEmpty()) {
            String error = response.getError();
            throw new ConnectorException(error != null && !error.isEmpty() ? error : "The connector did not return a signing request id");
        }

        logger.println("The signing request has been successfully submitted");
        logger.println(String.format("The signing request id: %s", signingRequestId));
        return new SubmitSigningRequestResult(UUID.fromString(signingRequestId), response.getSigningRequestUrl());
    }

    /// Uploads the unsigned artifact of a submitted signing request
    public void uploadUnsignedArtifact(UUID organizationId, UUID signingRequestId, File artifact) throws ConnectorException {
        inContext("uploading unsigned artifact", () -> {
            if (!artifact.isFile()) {
                throw new ConnectorException(String.format("Artifact file '%s' does not exist", artifact.getAbsolutePath()));
            }

            Request request = createRequestBuilder(signingRequestUrl(organizationId, signingRequestId) + "/UnsignedArtifact")
                    .post(RequestBody.create(artifact, OCTET_STREAM))
                    .build();

            logger.println("Uploading the unsigned artifact to the connector...");
            // send() only returns successful responses, they have no content
            send(request).close();
            logger.println("The unsigned artifact has been successfully uploaded");
            return null;
        });
    }

    /**
     * Polls the status until it is final.
     *
     * @throws ConnectorException if the signing request is not completed (e.g. denied), the timeout expired or the request fails
     */
    public void waitForFinalSigningRequestStatus(UUID organizationId, UUID signingRequestId) throws ConnectorException {
        logger.println("Checking the signing request status...");
        ConnectorSigningRequestStatusResponse statusResponse = RetryAndPolling.pollUntil(
                () -> getSigningRequestStatus(organizationId, signingRequestId),
                ConnectorSigningRequestStatusResponse::isFinalStatus,
                WAIT_BETWEEN_STATUS_CHECKS,
                waitForCompletionTimeout,
                status -> logger.println(String.format("Waiting for %d seconds before checking the signing request status again", WAIT_BETWEEN_STATUS_CHECKS.toSeconds()))
        );

        logger.println(statusResponse.isFinalStatus()
                ? "The signing request has reached a final status"
                : String.format("The signing request is not yet completed and is currently in '%s' state", statusResponse.getStatus()));

        SigningRequestStatus status = statusResponse.getStatus();
        if (status != SigningRequestStatus.Completed) {
            throw new ConnectorException(describeIncompleteStatus(status));
        }

        logger.println("The signing request is completed");
    }

    /// Downloads the signed artifact of a completed signing request into a temporary file
    public TemporaryFile downloadSignedArtifact(UUID organizationId, UUID signingRequestId) throws IOException, ConnectorException {
        Request request = createRequestBuilder(signingRequestUrl(organizationId, signingRequestId) + "/SignedArtifact")
                .get()
                .build();

        TemporaryFile signedArtifact = new TemporaryFile();
        try {
            inContext("downloading signed artifact", () -> {
                download(request, signedArtifact.getFile());
                return null;
            });
            return signedArtifact;
        } catch (ConnectorException ex) {
            signedArtifact.close();
            throw ex;
        }
    }

    /// Aborts all running requests, e.g. when the build is aborted
    public void cancel() {
        httpClient.dispatcher().cancelAll();
    }

    private ConnectorSigningRequestStatusResponse getSigningRequestStatus(UUID organizationId, UUID signingRequestId) throws ConnectorException {
        Request request = createRequestBuilder(signingRequestUrl(organizationId, signingRequestId) + "/Status")
                .get()
                .build();

        return inContext("getting signing request status", () -> readJson(send(request), ConnectorSigningRequestStatusResponse.class));
    }

    private void download(Request request, File targetFile) throws ConnectorException {
        try (Response response = send(request);
             InputStream stream = response.body().byteStream();
             OutputStream outStream = new FileOutputStream(targetFile)) {
            stream.transferTo(outStream);
        } catch (ConnectorException ex) {
            throw ex;
        } catch (IOException ex) {
            throw new ConnectorException(ex.getMessage(), ex);
        }
    }

    private static ConnectorSigningRequestSubmitRequest createSubmitRequest(SubmitSigningRequestStepInput input, String jobFullName, int buildNumber, String sha256ArtifactPath) {
        ConnectorSigningRequestSubmitRequest request = new ConnectorSigningRequestSubmitRequest();
        request.setJobFullName(jobFullName);
        request.setBuildNumber(buildNumber);
        request.setSha256ArtifactPath(sha256ArtifactPath);
        request.setSignPathProjectSlug(input.projectSlug());
        request.setSignPathSigningPolicySlug(input.signingPolicySlug());
        request.setSignPathArtifactConfigurationSlug(emptyToNull(input.artifactConfigurationSlug()));
        request.setSigningRequestDescription(emptyToNull(input.description()));
        request.setInputArtifactRetrievalUrl(emptyToNull(input.inputArtifactRetrievalUrl()));
        Map<String, String> httpHeaders = input.inputArtifactRetrievalHttpHeaders();
        request.setInputArtifactRetrievalHttpHeaders(httpHeaders != null && !httpHeaders.isEmpty() ? httpHeaders : null);
        request.setParameters(toParameterList(input.parameters()));
        return request;
    }

    private static List<ConnectorUserDefinedParameter> toParameterList(Map<String, String> parameters) {
        if (parameters == null || parameters.isEmpty()) {
            return null;
        }

        List<ConnectorUserDefinedParameter> result = new ArrayList<>();
        for (Map.Entry<String, String> entry : parameters.entrySet()) {
            result.add(new ConnectorUserDefinedParameter(entry.getKey(), entry.getValue()));
        }
        return result;
    }

    private static String emptyToNull(String value) {
        return value == null || value.isEmpty() ? null : value;
    }

    private void logConnectorLogs(List<ConnectorLogEntry> logs) {
        if (logs == null) {
            return;
        }

        for (ConnectorLogEntry entry : logs) {
            if (entry != null && entry.getMessage() != null && !entry.getMessage().isEmpty()) {
                logger.println(String.format("[CONNECTOR] %s", entry.getMessage()));
            }
        }
    }

    private static String describeIncompleteStatus(SigningRequestStatus status) {
        if (status == null) {
            return "The connector did not return a signing request status";
        }

        return switch (status) {
            case Denied -> "Signing request was denied";
            case Canceled -> "Signing request was canceled";
            case Failed -> "Signing request failed";
            case InProgress, WaitingForApproval -> "Timeout expired while waiting for signing request to complete";
            default -> String.format("Terminating because of unexpected signing request status: %s", status);
        };
    }

    private String signingRequestsUrl(UUID organizationId) {
        return String.format("%s%s/SigningRequests", endpointUrl, organizationId);
    }

    private String signingRequestUrl(UUID organizationId, UUID signingRequestId) {
        return String.format("%s/%s", signingRequestsUrl(organizationId), signingRequestId);
    }

    private Request.Builder createRequestBuilder(String url) {
        return new Request.Builder()
                .url(url)
                .addHeader("Authorization", String.format("Bearer %s", apiToken))
                .addHeader("User-Agent", userAgent);
    }

    /// Executes the request with retries and returns the response if it is successful
    private Response send(Request request) throws ConnectorException {
        Response response;
        try {
            // an aborted build cancels the running request and interrupts the thread, RetryAndPolling then stops retrying
            response = RetryAndPolling.executeWithRetries(httpClient, request, serviceUnavailableTimeout, logger::println);
        } catch (IOException ex) {
            throw new ConnectorException(ex.getMessage(), ex);
        }

        if (!response.isSuccessful()) {
            String error = formatResponseError(response);
            response.close();
            throw new ConnectorException(error);
        }

        return response;
    }

    /// Reads the JSON body and closes the response
    private static <T> T readJson(Response response, Class<T> type) throws ConnectorException {
        T result;
        try (Response ignored = response) {
            result = objectMapper.readValue(response.body().string(), type);
        } catch (IOException ex) {
            throw new ConnectorException(String.format("Reading the response of the SignPath Pipeline Connector failed: %s", ex.getMessage()), ex);
        }

        if (result == null) {
            throw new ConnectorException("The SignPath Pipeline Connector returned an empty response");
        }

        return result;
    }

    @FunctionalInterface
    private interface ConnectorCall<T> {
        T execute() throws ConnectorException;
    }

    /// Prefixes an error with the operation, e.g. "Error submitting signing request: ..." (the same wording as the TeamCity plugin)
    private static <T> T inContext(String operation, ConnectorCall<T> call) throws ConnectorException {
        try {
            return call.execute();
        } catch (ConnectorException ex) {
            throw new ConnectorException(String.format("Error %s: %s", operation, ex.getMessage()), ex);
        }
    }

    /// The message for an error response, e.g. "SignPath Pipeline Connector API returned status code 404 (Not Found). No endpoint was found"
    /// (the same wording as the TeamCity plugin).
    /// The connector describes its errors in the response, other components (e.g. a reverse proxy) return e.g. an HTML page or nothing.
    private static String formatResponseError(Response response) {
        // the reason phrase is sent by the server, it is empty for HTTP/2 responses
        String reasonPhrase = response.message().isBlank() ? "" : String.format(" (%s)", response.message());
        StringBuilder message = new StringBuilder(String.format("SignPath Pipeline Connector API returned status code %d%s.", response.code(), reasonPhrase));

        String body = "";
        try {
            body = response.body().string();
        } catch (IOException ignored) {
            // the status code is reported without the body
        }

        ConnectorErrorResponse errorResponse = null;
        try {
            errorResponse = objectMapper.readValue(body, ConnectorErrorResponse.class);
        } catch (JsonProcessingException ignored) {
            // the raw body is reported below
        }

        String reason = errorResponse == null
                ? body
                : Stream.of(errorResponse.error(), errorResponse.detail(), body)
                        .filter(text -> text != null && !text.isBlank())
                        .findFirst()
                        .orElse("");
        if (!reason.isBlank()) {
            message.append(' ').append(reason.trim());
        }

        if (response.code() == 401) {
            message.append(" Did you provide the correct API token?");
        }

        if (errorResponse != null && errorResponse.validationResult() != null && errorResponse.validationResult().errors() != null) {
            message.append(System.lineSeparator()).append("Validation errors:");
            for (ConnectorErrorResponse.ValidationError error : errorResponse.validationResult().errors()) {
                message.append(System.lineSeparator()).append("\t * ").append(error.error());
                if (error.howToFix() != null) {
                    message.append(". How to fix: ").append(error.howToFix());
                }
            }
        }

        return message.toString();
    }
}
