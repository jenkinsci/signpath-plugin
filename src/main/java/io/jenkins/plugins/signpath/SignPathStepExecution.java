package io.jenkins.plugins.signpath;

import com.cloudbees.plugins.credentials.CredentialsScope;
import edu.umd.cs.findbugs.annotations.NonNull;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import hudson.FilePath;
import hudson.model.TaskListener;
import hudson.util.Secret;
import io.jenkins.plugins.signpath.ApiIntegration.IConnectorClient;
import io.jenkins.plugins.signpath.ApiIntegration.IConnectorClientFactory;
import io.jenkins.plugins.signpath.Common.TemporaryFile;
import io.jenkins.plugins.signpath.Exceptions.ConnectorException;
import io.jenkins.plugins.signpath.Exceptions.SecretNotFoundException;
import io.jenkins.plugins.signpath.SecretRetrieval.SecretRetriever;
import org.jenkinsci.plugins.workflow.steps.StepContext;
import org.jenkinsci.plugins.workflow.steps.SynchronousNonBlockingStepExecution;

import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.UUID;

/**
 * The common part of the step executions: creating the connector client, downloading the signed artifact and
 * aborting running requests when the build is aborted.
 */
@SuppressFBWarnings(value = {"SE_NO_SERIALVERSIONID", "SE_TRANSIENT_FIELD_NOT_RESTORED"},
        justification = "Resume is not supported; the execution is never serialized, so all fields are deliberately transient.")
public abstract class SignPathStepExecution<T> extends SynchronousNonBlockingStepExecution<T> {
    // We do not support resuming execution and therefore can mark our fields as transient (=> not serialized)
    // If we want to support resuming, we need to remove 'transient' and make sure everything is serializable
    private transient final SecretRetriever secretRetriever;
    private transient final IConnectorClientFactory connectorClientFactory;
    protected transient final TaskListener taskListener;

    private transient volatile IConnectorClient connectorClient;

    protected SignPathStepExecution(SecretRetriever secretRetriever,
                                    IConnectorClientFactory connectorClientFactory,
                                    TaskListener taskListener,
                                    StepContext stepContext) {
        super(stepContext);
        this.secretRetriever = secretRetriever;
        this.connectorClientFactory = connectorClientFactory;
        this.taskListener = taskListener;
    }

    protected IConnectorClient createConnectorClient(String apiTokenCredentialId) throws SecretNotFoundException {
        Secret apiToken = secretRetriever.retrieveSecret(apiTokenCredentialId, new CredentialsScope[]{CredentialsScope.SYSTEM, CredentialsScope.GLOBAL});
        connectorClient = connectorClientFactory.create(apiToken);
        return connectorClient;
    }

    /// Downloads the signed artifact into the workspace, which may be on an agent
    protected static void downloadSignedArtifact(IConnectorClient client, UUID organizationId, UUID signingRequestId, FilePath workspace, String outputArtifactPath)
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
        IConnectorClient client = connectorClient;
        if (client != null) {
            client.cancel();
        }

        super.stop(cause);
    }
}
