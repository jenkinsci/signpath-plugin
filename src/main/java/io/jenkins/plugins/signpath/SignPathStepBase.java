package io.jenkins.plugins.signpath;

import io.jenkins.plugins.signpath.apiintegration.ApiConfiguration;
import io.jenkins.plugins.signpath.exceptions.SignPathStepInvalidArgumentException;
import lombok.Getter;
import org.jenkinsci.plugins.workflow.steps.Step;
import org.kohsuke.stapler.DataBoundSetter;

import java.time.Duration;
import java.util.UUID;

/**
 * A common base class for all SignPath API / Facade related Jenkins Steps
 * It encapsulates all required configuration related parameters
 * and helps share and re-use them across multiple steps
 * @see io.jenkins.plugins.signpath.apiintegration.ApiConfiguration
 */
@Getter
public abstract class SignPathStepBase extends Step {
    public static final String DEFAULT_API_TOKEN_CREDENTIAL_ID = "SignPath.ApiToken";

    // we set some sensible defaults for various timeouts, note that the
    // serviceUnavailableTimeoutInSeconds is used for upload, download and wait operations
    private int serviceUnavailableTimeoutInSeconds = (int) Duration.ofMinutes(10).toSeconds();
    private int uploadAndDownloadRequestTimeoutInSeconds = (int) Duration.ofMinutes(5).toSeconds();
    private int waitForCompletionTimeoutInSeconds = (int) Duration.ofMinutes(10).toSeconds();

    private String connectorEndpointSlug;
    private String apiTokenCredentialId = DEFAULT_API_TOKEN_CREDENTIAL_ID;

    private String getConnectorEndpointSlugWithGlobal() {
        return stepOrGlobal(connectorEndpointSlug, SignPathPluginGlobalConfiguration.get().getConnectorEndpointSlug());
    }

    @DataBoundSetter
    public void setConnectorEndpointSlug(String connectorEndpointSlug) {
        this.connectorEndpointSlug = connectorEndpointSlug;
    }

    @DataBoundSetter
    public void setApiTokenCredentialId(String apiTokenCredentialId) {
        this.apiTokenCredentialId = apiTokenCredentialId;
    }

    @DataBoundSetter
    public void setServiceUnavailableTimeoutInSeconds(int serviceUnavailableTimeoutInSeconds) {
        this.serviceUnavailableTimeoutInSeconds = serviceUnavailableTimeoutInSeconds;
    }

    @DataBoundSetter
    public void setUploadAndDownloadRequestTimeoutInSeconds(int uploadAndDownloadRequestTimeoutInSeconds) {
        this.uploadAndDownloadRequestTimeoutInSeconds = uploadAndDownloadRequestTimeoutInSeconds;
    }

    @DataBoundSetter
    public void setWaitForCompletionTimeoutInSeconds(int waitForCompletionTimeoutInSeconds) {
        this.waitForCompletionTimeoutInSeconds = waitForCompletionTimeoutInSeconds;
    }

    protected ApiConfiguration getAndValidateApiConfiguration() throws SignPathStepInvalidArgumentException {
        String connectorUrl = SignPathPluginGlobalConfiguration.get().getConnectorURL();
        if (connectorUrl == null || connectorUrl.isEmpty()) {
            throw new SignPathStepInvalidArgumentException("connectorUrl must be configured in Jenkins system configuration under 'Code Signing with SignPath'");
        }
        if (!SignPathPluginGlobalConfiguration.isValidUrl(connectorUrl)) {
            throw new SignPathStepInvalidArgumentException(connectorUrl + " must be a valid url");
        }

        String endpointSlug = getConnectorEndpointSlugWithGlobal();
        if (endpointSlug == null || endpointSlug.isEmpty()) {
            throw new SignPathStepInvalidArgumentException("connectorEndpointSlug must be configured in Jenkins system configuration under 'Code Signing with SignPath' or set at the step level");
        }

        return new ApiConfiguration(
                SignPathPluginGlobalConfiguration.toUrl(connectorUrl),
                endpointSlug,
                getServiceUnavailableTimeoutInSeconds(),
                getUploadAndDownloadRequestTimeoutInSeconds(),
                getWaitForCompletionTimeoutInSeconds());
    }

    protected UUID ensureValidUUID(String input, String name) throws SignPathStepInvalidArgumentException {
        if (!SignPathPluginGlobalConfiguration.isValidUUID(ensureNotNull(input, name))) {
            throw new SignPathStepInvalidArgumentException(name + " must be a valid uuid");
        }

        return UUID.fromString(input);
    }

    protected String ensureNotNull(String input, String name) throws SignPathStepInvalidArgumentException {
        if (input == null)
            throw new SignPathStepInvalidArgumentException(name + " must be set");

        return input;
    }

    /// The value set at the step level overrides the global one
    protected static String stepOrGlobal(String stepLevelValue, String globalValue) {
        return stepLevelValue == null || stepLevelValue.isEmpty() ? globalValue : stepLevelValue;
    }
}
