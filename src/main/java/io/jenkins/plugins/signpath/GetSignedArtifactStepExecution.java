package io.jenkins.plugins.signpath;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import hudson.FilePath;
import hudson.model.TaskListener;
import io.jenkins.plugins.signpath.apiintegration.ApiConfiguration;
import io.jenkins.plugins.signpath.apiintegration.ConnectorClient;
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

    protected GetSignedArtifactStepExecution(GetSignedArtifactStepInput input, ApiConfiguration apiConfiguration, StepContext stepContext) {
        super(apiConfiguration, stepContext);
        this.input = input;
    }

    @Override
    protected Void run() throws IOException, InterruptedException {
        PrintStream logger = getRequired(TaskListener.class).getLogger();
        logger.printf("Downloading signed artifact for organization: %s and signingRequest: %s%n", input.getOrganizationId(), input.getSigningRequestId());

        FilePath workspace = getRequired(FilePath.class);
        ConnectorClient connectorClient = createConnectorClient(input.getApiTokenCredentialId(), logger);
        connectorClient.waitForFinalSigningRequestStatus(input.getOrganizationId(), input.getSigningRequestId());
        downloadSignedArtifact(connectorClient, input.getOrganizationId(), input.getSigningRequestId(), workspace, input.getOutputArtifactPath());
        logger.println("Downloading signed artifact succeeded");

        return null; // Void in java is just a placeholder-class for generics where we don't want a return
    }
}
