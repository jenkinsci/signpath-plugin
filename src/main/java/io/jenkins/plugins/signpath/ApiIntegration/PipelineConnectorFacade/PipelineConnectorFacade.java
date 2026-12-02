package io.jenkins.plugins.signpath.ApiIntegration.PipelineConnectorFacade;
//</editor-fold>
import io.jenkins.plugins.signpath.ApiIntegration.ApiConfiguration;
import io.jenkins.plugins.signpath.ApiIntegration.Model.ConnectorSigningRequestModel;
import io.jenkins.plugins.signpath.ApiIntegration.Model.SubmitSigningRequestResult;
import io.jenkins.plugins.signpath.ApiIntegration.IPipelineConnectorFacade;
import io.jenkins.plugins.signpath.ApiIntegration.PipelineConnectorClient.Model.ConnectorLogEntry;
import io.jenkins.plugins.signpath.ApiIntegration.PipelineConnectorClient.Model.ConnectorSigningRequestStatusResponse;
import io.jenkins.plugins.signpath.ApiIntegration.PipelineConnectorClient.Model.ConnectorSigningRequestSubmitRequest;
import io.jenkins.plugins.signpath.ApiIntegration.PipelineConnectorClient.Model.ConnectorSubmitSigningRequestResponse;
import io.jenkins.plugins.signpath.ApiIntegration.PipelineConnectorClient.Model.ConnectorUserDefinedParameter;
import io.jenkins.plugins.signpath.ApiIntegration.PipelineConnectorClient.PipelineConnectorClient;
import io.jenkins.plugins.signpath.ApiIntegration.PipelineConnectorClient.PipelineConnectorClientSettings;
import io.jenkins.plugins.signpath.ApiIntegration.SignPathCredentials;
import io.jenkins.plugins.signpath.Common.PluginConstants;
import io.jenkins.plugins.signpath.Common.TemporaryFile;
import io.jenkins.plugins.signpath.Exceptions.PipelineConnectorFacadeCallException;
import io.jenkins.plugins.signpath.ApiIntegration.PipelineConnectorClient.SignPathClientException;
import io.jenkins.plugins.signpath.Common.SignPathClientSimpleLogger;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;
import jenkins.model.Jenkins;

public class PipelineConnectorFacade implements IPipelineConnectorFacade {

    private final PipelineConnectorClient client;
    private final SignPathCredentials credentials;
    private final SignPathClientSimpleLogger logger;
    private final String endpointSlug;

    public PipelineConnectorFacade(SignPathCredentials credentials, ApiConfiguration apiConfiguration, SignPathClientSimpleLogger logger) {
        this.credentials = credentials;
        this.logger = logger;
        this.endpointSlug = apiConfiguration.getEndpointSlug();
        String baseUrl = apiConfiguration.getConnectorUrl().toString();
        if(!baseUrl.endsWith("/")) {
            baseUrl = baseUrl + "/";
        }
        this.client = new PipelineConnectorClient(baseUrl, logger,
            new PipelineConnectorClientSettings(
                apiConfiguration.getServiceUnavailableTimeoutInSeconds(),
                apiConfiguration.getUploadAndDownloadRequestTimeoutInSeconds(),
                apiConfiguration.getWaitForCompletionTimeoutInSeconds(),
                apiConfiguration.getWaitBetweenReadinessChecksInSeconds(),
                buildUserAgent()
            ), apiConfiguration.getServiceUnavailableTimeoutInSeconds());
    }

    @Override
    public SubmitSigningRequestResult submitSigningRequest(ConnectorSigningRequestModel submitModel) throws PipelineConnectorFacadeCallException {
        try {
            ConnectorSigningRequestSubmitRequest request = buildSubmitRequest(submitModel);
            ConnectorSubmitSigningRequestResponse response = this.client.submitSigningRequest(
                    credentials.getApiToken().getPlainText(),
                    PluginConstants.BUILD_SYSTEM_TYPE,
                    endpointSlug,
                    submitModel.getOrganizationId().toString(),
                    request);

            logConnectorLogs(response.getLogs());

            if (response.getSigningRequestId() == null || response.getSigningRequestId().isEmpty()) {
                String message = (response.getError() != null && !response.getError().isEmpty())
                        ? response.getError()
                        : "The connector did not return a signing request id";
                throw new PipelineConnectorFacadeCallException(message);
            }

            return new SubmitSigningRequestResult(
                    UUID.fromString(response.getSigningRequestId()),
                    response.getSigningRequestUrl());
        } catch (SignPathClientException ex) {
            Logger.getLogger(PipelineConnectorFacade.class.getName()).log(Level.SEVERE, null, ex);
            throw new PipelineConnectorFacadeCallException(ex.getMessage());
        }
    }

    @Override
    public void uploadUnsignedArtifact(UUID organizationId, UUID signingRequestId, File unsignedArtifact) throws PipelineConnectorFacadeCallException {
        try {
            client.uploadUnsignedArtifact(
                    credentials.getApiToken().getPlainText(),
                    PluginConstants.BUILD_SYSTEM_TYPE,
                    endpointSlug,
                    organizationId.toString(),
                    signingRequestId.toString(),
                    unsignedArtifact);
        } catch (SignPathClientException ex) {
            Logger.getLogger(PipelineConnectorFacade.class.getName()).log(Level.SEVERE, null, ex);
            throw new PipelineConnectorFacadeCallException(ex.getMessage());
        }
    }

    @Override
    public void waitForFinalSigningRequestStatus(UUID organizationId, UUID signingRequestId) throws PipelineConnectorFacadeCallException {
        try {
            ConnectorSigningRequestStatusResponse statusResponse = client.waitForFinalSigningRequestStatus(
                    credentials.getApiToken().getPlainText(),
                    PluginConstants.BUILD_SYSTEM_TYPE,
                    endpointSlug,
                    organizationId.toString(),
                    signingRequestId.toString());
            if (!statusResponse.isFinalStatus()) {
                throw new PipelineConnectorFacadeCallException("Timeout expired while waiting for signing request to complete");
            }
        } catch (SignPathClientException ex) {
            Logger.getLogger(PipelineConnectorFacade.class.getName()).log(Level.SEVERE, null, ex);
            throw new PipelineConnectorFacadeCallException(ex.getMessage());
        }
    }

    @Override
    public TemporaryFile getSignedArtifact(UUID organizationId, UUID signingRequestID) throws IOException, PipelineConnectorFacadeCallException {
        TemporaryFile outputArtifact = new TemporaryFile();

        try {
            waitForFinalSigningRequestStatus(organizationId, signingRequestID);

            client.downloadSignedArtifact(
                    credentials.getApiToken().getPlainText(),
                    PluginConstants.BUILD_SYSTEM_TYPE,
                    endpointSlug,
                    organizationId.toString(),
                    signingRequestID.toString(),
                    outputArtifact.getFile());
            return outputArtifact;
        }
        catch (SignPathClientException ex) {
            throw new PipelineConnectorFacadeCallException(ex.getMessage());
        }
    }

    private ConnectorSigningRequestSubmitRequest buildSubmitRequest(ConnectorSigningRequestModel submitModel) {
        ConnectorSigningRequestSubmitRequest request = new ConnectorSigningRequestSubmitRequest();
        request.setJobFullName(submitModel.getJobFullName());
        request.setBuildNumber(submitModel.getBuildNumber());
        request.setSha256ArtifactPath(submitModel.getSha256ArtifactPath());
        request.setSignPathProjectSlug(submitModel.getProjectSlug());
        request.setSignPathSigningPolicySlug(submitModel.getSigningPolicySlug());
        request.setSignPathArtifactConfigurationSlug(emptyToNull(submitModel.getArtifactConfigurationSlug()));
        request.setSigningRequestDescription(emptyToNull(submitModel.getDescription()));
        request.setInputArtifactRetrievalUrl(emptyToNull(submitModel.getInputArtifactRetrievalUrl()));
        Map<String, String> httpHeaders = submitModel.getInputArtifactRetrievalHttpHeaders();
        request.setInputArtifactRetrievalHttpHeaders((httpHeaders != null && !httpHeaders.isEmpty()) ? httpHeaders : null);
        request.setParameters(toParameterList(submitModel.getParameters()));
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
        return (value == null || value.isEmpty()) ? null : value;
    }

    private void logConnectorLogs(List<ConnectorLogEntry> logs) {
        if (logs == null) {
            return;
        }
        for (ConnectorLogEntry entry : logs) {
            if (entry != null && entry.getMessage() != null && !entry.getMessage().isEmpty()) {
                logger.log(String.format("[CONNECTOR] %s", entry.getMessage()));
            }
        }
    }

    private String buildUserAgent(){
        return String.format("SignPath.Plugins.Jenkins/%1$s (OpenJDK %2$s; Jenkins %3$s)",
                PipelineConnectorFacade.class.getPackage().getImplementationVersion(),
                System.getProperty("java.version"),
                Jenkins.getVersion());
    }
}
