package io.jenkins.plugins.signpath;

import com.cloudbees.plugins.credentials.CredentialsScope;
import edu.umd.cs.findbugs.annotations.NonNull;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import hudson.FilePath;
import hudson.util.Secret;
import io.jenkins.plugins.signpath.apiintegration.ApiConfiguration;
import io.jenkins.plugins.signpath.apiintegration.ConnectorClient;
import io.jenkins.plugins.signpath.common.TemporaryFile;
import io.jenkins.plugins.signpath.exceptions.ConnectorException;
import io.jenkins.plugins.signpath.exceptions.SecretNotFoundException;
import io.jenkins.plugins.signpath.secretretrieval.SecretRetriever;
import jenkins.model.Jenkins;
import org.jenkinsci.plugins.workflow.steps.StepContext;
import org.jenkinsci.plugins.workflow.steps.SynchronousNonBlockingStepExecution;

import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.util.UUID;

/**
 * The common part of the step executions: creating the connector client, downloading the signed artifact and
 * aborting running requests when the build is aborted.
 */
@SuppressFBWarnings(value = "SE_TRANSIENT_FIELD_NOT_RESTORED",
        justification = "Resume is not supported; the execution is never serialized, so all fields are deliberately transient.")
public abstract class SignPathStepExecution<T> extends SynchronousNonBlockingStepExecution<T> {
    private static final CredentialsScope[] API_TOKEN_SCOPES = {CredentialsScope.SYSTEM, CredentialsScope.GLOBAL};

    // We do not support resuming execution and therefore can mark our fields as transient (=> not serialized)
    // If we want to support resuming, we need to remove 'transient' and make sure everything is serializable
    private transient final ApiConfiguration apiConfiguration;

    private transient volatile ConnectorClient connectorClient;

    protected SignPathStepExecution(ApiConfiguration apiConfiguration, StepContext stepContext) {
        super(stepContext);
        this.apiConfiguration = apiConfiguration;
    }

    /// A value of the step context that the step descriptor requires
    protected <C> C getRequired(Class<C> type) throws IOException, InterruptedException {
        C value = getContext().get(type);
        if (value == null) {
            throw new IllegalStateException(String.format("%s is not available in the step context", type.getSimpleName()));
        }

        return value;
    }

    protected ConnectorClient createConnectorClient(String apiTokenCredentialId, PrintStream logger) throws SecretNotFoundException {
        Secret apiToken = new SecretRetriever(Jenkins.get()).retrieveSecret(apiTokenCredentialId, API_TOKEN_SCOPES);
        connectorClient = new ConnectorClient(apiConfiguration, apiToken.getPlainText(), buildUserAgent(), logger);
        return connectorClient;
    }

    /// Downloads the signed artifact into the workspace, which may be on an agent
    protected static void downloadSignedArtifact(ConnectorClient client, UUID organizationId, UUID signingRequestId, FilePath workspace, String outputArtifactPath)
            throws IOException, InterruptedException, ConnectorException {
        // the temporary file on the controller is deleted after its content is copied to the workspace
        try (TemporaryFile signedArtifact = client.downloadSignedArtifact(organizationId, signingRequestId);
             InputStream signedArtifactStream = new FileInputStream(signedArtifact.getFile())) {
            workspace.child(outputArtifactPath).copyFrom(signedArtifactStream);
        }
    }

    /// The interrupt of the step's thread does not abort a request that is waiting for the server, so it is canceled
    @Override
    public void stop(@NonNull Throwable cause) throws Exception {
        ConnectorClient client = connectorClient;
        if (client != null) {
            client.cancel();
        }

        super.stop(cause);
    }

    private static String buildUserAgent() {
        return String.format("SignPath.Plugins.Jenkins/%1$s (OpenJDK %2$s; Jenkins %3$s)",
                SignPathStepExecution.class.getPackage().getImplementationVersion(),
                System.getProperty("java.version"),
                Jenkins.getVersion());
    }
}
