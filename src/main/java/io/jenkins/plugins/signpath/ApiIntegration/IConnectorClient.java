package io.jenkins.plugins.signpath.ApiIntegration;

import io.jenkins.plugins.signpath.ApiIntegration.Model.ConnectorSigningRequestModel;
import io.jenkins.plugins.signpath.ApiIntegration.Model.SubmitSigningRequestResult;
import io.jenkins.plugins.signpath.Common.TemporaryFile;
import io.jenkins.plugins.signpath.Exceptions.ConnectorException;

import java.io.File;
import java.io.IOException;
import java.util.UUID;

/**
 * A client for the SignPath Pipeline Connector
 */
public interface IConnectorClient {

    /**
     * Submits a signing request to the SignPath Pipeline Connector. The connector pulls the
     * SHA-256 sidecar from the Jenkins build's archived artifacts and forwards the request to the SignPath Application.
     *
     * @param submitModel all the (non-authentication) parameters including job/build identity and slugs
     * @return the signing request ID and web link to the signing request
     * @throws ConnectorException if the connector rejects the request (e.g. misconfiguration) or cannot be reached
     */
    SubmitSigningRequestResult submitSigningRequest(ConnectorSigningRequestModel submitModel) throws ConnectorException;

    /**
     * Uploads the unsigned artifact for a previously submitted signing request.
     *
     * @param organizationId   the organization ID where the signing request resides
     * @param signingRequestId the signing request ID as returned by submitSigningRequest
     * @param unsignedArtifact the unsigned artifact to upload
     * @throws ConnectorException if the upload fails
     */
    void uploadUnsignedArtifact(UUID organizationId, UUID signingRequestId, File unsignedArtifact) throws ConnectorException;

    /**
     * Waits for a signing request to reach a final status.
     *
     * @param organizationId   the organization ID where the signing request resides
     * @param signingRequestId the signing request ID as returned by submitSigningRequest
     * @throws ConnectorException if the signing request is not completed (e.g. denied), the timeout expired or the request fails
     */
    void waitForFinalSigningRequestStatus(UUID organizationId, UUID signingRequestId) throws ConnectorException;

    /**
     * Downloads the signed artifact of a completed signing request.
     *
     * @param organizationId   the organization ID where the signing request resides
     * @param signingRequestId the signing request ID as returned by submitSigningRequest
     * @return the signed artifact in form of a TemporaryFile
     * @throws IOException        if the temporary file cannot be created
     * @throws ConnectorException if the download fails
     */
    TemporaryFile downloadSignedArtifact(UUID organizationId, UUID signingRequestId) throws IOException, ConnectorException;

    /**
     * Aborts all running requests, e.g. when the build is aborted.
     */
    void cancel();
}
