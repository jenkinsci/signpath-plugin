package io.jenkins.plugins.signpath;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import hudson.FilePath;
import hudson.model.TaskListener;
import io.jenkins.plugins.signpath.ApiIntegration.IConnectorClient;
import io.jenkins.plugins.signpath.ApiIntegration.IConnectorClientFactory;
import io.jenkins.plugins.signpath.Exceptions.ConnectorException;
import io.jenkins.plugins.signpath.Exceptions.SecretNotFoundException;
import io.jenkins.plugins.signpath.Exceptions.SignPathStepFailedException;
import io.jenkins.plugins.signpath.SecretRetrieval.SecretRetriever;
import org.jenkinsci.plugins.workflow.steps.StepContext;

import java.io.IOException;
import java.io.PrintStream;

/**
 * The step-execution for the
 *
 * @see GetSignedArtifactStep
 */
@SuppressFBWarnings(value = {"SE_NO_SERIALVERSIONID", "SE_TRANSIENT_FIELD_NOT_RESTORED"},
        justification = "Resume is not supported; the execution is never serialized, so all fields are deliberately transient.")
public class GetSignedArtifactStepExecution extends SignPathStepExecution<Void> {
    private transient final GetSignedArtifactStepInput input;

    protected GetSignedArtifactStepExecution(GetSignedArtifactStepInput input,
                                             SecretRetriever secretRetriever,
                                             IConnectorClientFactory connectorClientFactory,
                                             TaskListener taskListener,
                                             StepContext stepContext) {
        super(secretRetriever, connectorClientFactory, taskListener, stepContext);
        this.input = input;
    }

    @Override
    protected Void run() throws SignPathStepFailedException {
        PrintStream logger = taskListener.getLogger();

        logger.printf("Downloading signed artifact for organization: %s and signingRequest: %s%n", input.getOrganizationId(), input.getSigningRequestId());

        try {
            FilePath workspace = getContext().get(FilePath.class);
            if (workspace == null) {
                throw new IOException("Could not obtain workspace from step context.");
            }

            IConnectorClient connectorClient = createConnectorClient(input.getApiTokenCredentialId());
            connectorClient.waitForFinalSigningRequestStatus(input.getOrganizationId(), input.getSigningRequestId());
            downloadSignedArtifact(connectorClient, input.getOrganizationId(), input.getSigningRequestId(), workspace, input.getOutputArtifactPath());
            logger.println("Downloading signed artifact succeeded");
        } catch (SecretNotFoundException | ConnectorException | IOException | InterruptedException ex) {
            logger.printf("Downloading signed artifact failed %s%n", ex.getMessage());
            throw new SignPathStepFailedException("Downloading signed artifact failed: " + ex.getMessage(), ex);
        }

        return null; // Void in java is just a placeholder-class for generics where we don't want a return
    }
}
