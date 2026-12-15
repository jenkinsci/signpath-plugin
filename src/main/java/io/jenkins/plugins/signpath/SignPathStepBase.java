package io.jenkins.plugins.signpath;

import hudson.AbortException;
import io.jenkins.plugins.signpath.pipelineconnector.ApiConfiguration;
import lombok.Getter;
import org.jenkinsci.plugins.workflow.steps.Step;
import org.kohsuke.stapler.DataBoundSetter;

import java.time.Duration;
import java.util.UUID;

/**
 * A common base class for all SignPath API / Facade related Jenkins Steps
 * It encapsulates all required configuration related parameters
 * and helps share and re-use them across multiple steps
 * @see io.jenkins.plugins.signpath.pipelineconnector.ApiConfiguration
 */
@Getter
public abstract class SignPathStepBase extends Step {
    public static final String DEFAULT_API_TOKEN_CREDENTIAL_ID = "SignPath.ApiToken";
    private static final int MIN_TIMEOUT_IN_SECONDS = 10;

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

    protected ApiConfiguration getAndValidateApiConfiguration() throws AbortException {
        String connectorUrl = SignPathPluginGlobalConfiguration.get().getConnectorURL();
        if (connectorUrl == null || connectorUrl.isEmpty()) {
            throw new AbortException("connectorUrl must be configured in Jenkins system configuration under 'Code Signing with SignPath'");
        }
        if (!SignPathPluginGlobalConfiguration.isValidUrl(connectorUrl)) {
            throw new AbortException(connectorUrl + " must be a valid url");
        }

        String endpointSlug = getConnectorEndpointSlugWithGlobal();
        if (endpointSlug == null || endpointSlug.isEmpty()) {
            throw new AbortException("connectorEndpointSlug must be configured in Jenkins system configuration under 'Code Signing with SignPath' or set at the step level");
        }

        ensureMinTimeout(getServiceUnavailableTimeoutInSeconds(), "serviceUnavailableTimeoutInSeconds");
        ensureMinTimeout(getWaitForCompletionTimeoutInSeconds(), "waitForCompletionTimeoutInSeconds");

        return new ApiConfiguration(
                SignPathPluginGlobalConfiguration.toUrl(connectorUrl),
                endpointSlug,
                getServiceUnavailableTimeoutInSeconds(),
                getUploadAndDownloadRequestTimeoutInSeconds(),
                getWaitForCompletionTimeoutInSeconds());
    }

    /// The timeouts of the retries and the polling must leave time for at least one retry (after 1 second) or status check (after 5 seconds)
    private static void ensureMinTimeout(int timeoutInSeconds, String name) throws AbortException {
        if (timeoutInSeconds < MIN_TIMEOUT_IN_SECONDS) {
            throw new AbortException(String.format("%s must be at least %d", name, MIN_TIMEOUT_IN_SECONDS));
        }
    }

    protected UUID ensureValidUUID(String input, String name) throws AbortException {
        if (!SignPathPluginGlobalConfiguration.isValidUUID(ensureNotNull(input, name))) {
            throw new AbortException(name + " must be a valid uuid");
        }

        return UUID.fromString(input);
    }

    protected String ensureNotNull(String input, String name) throws AbortException {
        if (input == null)
            throw new AbortException(name + " must be set");

        return input;
    }

    /// The value set at the step level overrides the global one
    protected static String stepOrGlobal(String stepLevelValue, String globalValue) {
        return stepLevelValue == null || stepLevelValue.isEmpty() ? globalValue : stepLevelValue;
    }
}
