package io.jenkins.plugins.signpath.ApiIntegration.PipelineConnectorClient;

import io.jenkins.plugins.signpath.ApiIntegration.PipelineConnectorClient.Model.ConnectorSigningRequestStatusResponse;
import io.jenkins.plugins.signpath.ApiIntegration.PipelineConnectorClient.Model.ConnectorSigningRequestSubmitRequest;
import io.jenkins.plugins.signpath.ApiIntegration.PipelineConnectorClient.Model.ConnectorSubmitSigningRequestResponse;
import io.jenkins.plugins.signpath.ApiIntegration.PipelineConnectorClient.Model.SigningRequestStatus;
import io.jenkins.plugins.signpath.Common.SignPathClientSimpleLogger;

import java.io.File;
import java.time.Duration;
import java.util.Objects;

/**
 * Client for the SignPath Pipeline Connector. It talks to the connector's build-system routes rather than the
 * SignPath Application API directly. The connector pulls the artifact from the build system and forwards the request
 * to the Application; authentication is the SignPath API token only (Bearer).
 */
public class PipelineConnectorClient {

    private static final int defaultRequestTimeout = 100;

    private final SignPathClientSimpleLogger logger;
    private final PipelineConnectorClientSettings settings;
    private final PipelineConnectorHttpClient httpClient;

    public PipelineConnectorClient(String connectorBaseUrl, SignPathClientSimpleLogger logger, PipelineConnectorClientSettings settings, int requestTimeout) {
        this.logger = logger;
        this.settings = settings;
        this.httpClient = new PipelineConnectorHttpClient(connectorBaseUrl, logger, settings, requestTimeout);
    }

    public PipelineConnectorClient(String connectorBaseUrl, SignPathClientSimpleLogger logger, PipelineConnectorClientSettings settings) {
        this(connectorBaseUrl, logger, settings, defaultRequestTimeout);
    }

    /**
     * Submits a signing request to the connector's build-system route.
     *
     * @param apiToken        the SignPath API token (sent as Bearer authorization)
     * @param buildSystemType the connector build-system path segment (e.g. "Jenkins")
     * @param endpointSlug    the connector endpoint slug
     * @param organizationId  the SignPath organization id
     * @param submitRequest   the request body
     * @return the connector submit response (signing request id, web url, logs)
     */
    public ConnectorSubmitSigningRequestResponse submitSigningRequest(
            String apiToken,
            String buildSystemType,
            String endpointSlug,
            String organizationId,
            ConnectorSigningRequestSubmitRequest submitRequest) throws SignPathClientException {

        requireNotEmpty(apiToken, "SignPath API token is empty");
        requireNotEmpty(buildSystemType, "Build system type is empty");
        requireNotEmpty(endpointSlug, "Connector endpoint slug is empty");
        requireNotEmpty(organizationId, "Organization ID is empty");
        Objects.requireNonNull(submitRequest, "Submit request is null");

        logger.log(String.format("[PARAM] serviceUnavailableTimeoutInSeconds: %s", this.settings.getServiceUnavailableTimeoutInSeconds()));
        logger.log(String.format("[PARAM] uploadAndDownloadRequestTimeoutInSeconds: %s", this.settings.getUploadAndDownloadRequestTimeoutInSeconds()));

        logger.log("The signing request is being submitted to the connector...");
        ConnectorSubmitSigningRequestResponse response = httpClient.submitSigningRequestHttp(
                apiToken, buildSystemType, endpointSlug, organizationId, submitRequest);
        logger.log("The signing request has been successfully submitted");
        logger.log(String.format("The signing request id: %s", response.getSigningRequestId()));
        return response;
    }

    public ConnectorSigningRequestStatusResponse getSigningRequestStatus(
            String apiToken,
            String buildSystemType,
            String endpointSlug,
            String organizationId,
            String signingRequestId) {

        requireNotEmpty(apiToken, "SignPath API token is empty");
        requireNotEmpty(buildSystemType, "Build system type is empty");
        requireNotEmpty(endpointSlug, "Connector endpoint slug is empty");
        requireNotEmpty(organizationId, "Organization ID is empty");
        requireNotEmpty(signingRequestId, "Signing request ID is empty");

        return httpClient.getSigningRequestStatusHttp(
                apiToken, buildSystemType, endpointSlug, organizationId, signingRequestId);
    }

    public ConnectorSigningRequestStatusResponse waitForFinalSigningRequestStatus(
            String apiToken,
            String buildSystemType,
            String endpointSlug,
            String organizationId,
            String signingRequestId) throws SignPathClientException {

        requireNotEmpty(apiToken, "SignPath API token is empty");
        requireNotEmpty(buildSystemType, "Build system type is empty");
        requireNotEmpty(endpointSlug, "Connector endpoint slug is empty");
        requireNotEmpty(organizationId, "Organization ID is empty");
        requireNotEmpty(signingRequestId, "Signing request ID is empty");

        logger.log("Checking the signing request status...");
        int waitForCompletionTimeoutInSeconds = this.settings.getWaitForCompletionTimeoutInSeconds();
        int waitBetweenReadinessChecksInSeconds = this.settings.getWaitBetweenReadinessChecksInSeconds();

        ConnectorSigningRequestStatusResponse statusResponse = RetryAndPolling.pollUntil(
                () -> getSigningRequestStatus(apiToken, buildSystemType, endpointSlug, organizationId, signingRequestId),
                ConnectorSigningRequestStatusResponse::isFinalStatus,
                Duration.ofSeconds(waitBetweenReadinessChecksInSeconds),
                Duration.ofSeconds(waitForCompletionTimeoutInSeconds),
                sr -> logger.log(String.format("Waiting for %d seconds before checking the signing request status again", waitBetweenReadinessChecksInSeconds))
        );

        logger.log(statusResponse.isFinalStatus()
                ? "The signing request has reached a final status"
                : String.format("The signing request is not yet completed and is currently in '%s' state", statusResponse.getStatus()));

        SigningRequestStatus signingRequestStatus = statusResponse.getStatus();
        if (signingRequestStatus != SigningRequestStatus.Completed) {
            // we were waiting for a while, but request is still not completed
            switch (signingRequestStatus) {
                case Denied:
                    throw new SignPathClientException("Signing request was denied");
                case Canceled:
                    throw new SignPathClientException("Signing request was canceled");
                case Failed:
                    throw new SignPathClientException("Signing request failed");
                case InProgress:
                case WaitingForApproval:
                    throw new SignPathClientException("Timeout expired while waiting for signing request to complete");
                default:
                    throw new SignPathClientException(
                            String.format("Terminating because of unexpected signing request status: %s", signingRequestStatus));
            }
        }

        logger.log("The signing request is completed");
        return statusResponse;
    }

    /**
     * Uploads the unsigned artifact for a signing request that was submitted through the connector and
     * requires the artifact to be pushed (i.e. the connector returned an upload link).
     *
     * @param apiToken         the SignPath API token (sent as Bearer token)
     * @param buildSystemType  the connector build-system path segment (e.g. "Jenkins")
     * @param endpointSlug     the connector endpoint slug
     * @param organizationId   the SignPath organization id
     * @param signingRequestId the signing request id
     * @param artifact         the unsigned artifact file
     */
    public void uploadUnsignedArtifact(
            String apiToken,
            String buildSystemType,
            String endpointSlug,
            String organizationId,
            String signingRequestId,
            File artifact) throws SignPathClientException {

        requireNotEmpty(apiToken, "SignPath API token is empty");
        requireNotEmpty(buildSystemType, "Build system type is empty");
        requireNotEmpty(endpointSlug, "Connector endpoint slug is empty");
        requireNotEmpty(organizationId, "Organization ID is empty");
        requireNotEmpty(signingRequestId, "Signing request ID is empty");
        Objects.requireNonNull(artifact, "Artifact is null");

        logger.log("Uploading the unsigned artifact to the connector...");
        httpClient.uploadUnsignedArtifactHttp(
                apiToken, buildSystemType, endpointSlug, organizationId, signingRequestId, artifact);
        logger.log("The unsigned artifact has been successfully uploaded");
    }

    public void downloadSignedArtifact(
            String apiToken,
            String buildSystemType,
            String endpointSlug,
            String organizationId,
            String signingRequestId,
            File artifactTargetFile) throws SignPathClientException {

        requireNotEmpty(apiToken, "SignPath API token is empty");
        requireNotEmpty(buildSystemType, "Build system type is empty");
        requireNotEmpty(endpointSlug, "Connector endpoint slug is empty");
        requireNotEmpty(organizationId, "Organization ID is empty");
        requireNotEmpty(signingRequestId, "Signing request ID is empty");
        Objects.requireNonNull(artifactTargetFile, "Artifact target file is null");

        httpClient.downloadSignedArtifactHttp(
                apiToken, buildSystemType, endpointSlug, organizationId, signingRequestId, artifactTargetFile);
    }

    private static void requireNotEmpty(String value, String message) {
        if (value == null || value.isEmpty()) {
            throw new IllegalArgumentException(message);
        }
    }
}
