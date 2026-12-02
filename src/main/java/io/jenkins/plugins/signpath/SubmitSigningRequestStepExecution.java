package io.jenkins.plugins.signpath;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import hudson.FilePath;
import hudson.Launcher;
import hudson.model.Run;
import hudson.model.TaskListener;
import io.jenkins.plugins.signpath.apiintegration.ApiConfiguration;
import io.jenkins.plugins.signpath.apiintegration.ConnectorClient;
import io.jenkins.plugins.signpath.apiintegration.model.ConnectorSigningRequestModel;
import io.jenkins.plugins.signpath.apiintegration.model.SubmitSigningRequestResult;
import io.jenkins.plugins.signpath.artifacts.ArtifactFileManager;
import io.jenkins.plugins.signpath.artifacts.ComputeArtifactHashCallable;
import io.jenkins.plugins.signpath.common.TemporaryFile;
import io.jenkins.plugins.signpath.exceptions.*;
import jenkins.model.Jenkins;
import org.jenkinsci.plugins.workflow.steps.StepContext;

import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.nio.file.Files;
import java.util.UUID;

/**
 * The step-execution for the
 * @see SubmitSigningRequestStep
 */
@SuppressFBWarnings(value = {"SE_NO_SERIALVERSIONID", "SE_TRANSIENT_FIELD_NOT_RESTORED"},
        justification = "Resume is not supported; the execution is never serialized, so all fields are deliberately transient.")
public class SubmitSigningRequestStepExecution extends SignPathStepExecution<String> {
    private transient final SubmitSigningRequestStepInput input;

    protected SubmitSigningRequestStepExecution(SubmitSigningRequestStepInput input, ApiConfiguration apiConfiguration, StepContext stepContext) {
        super(apiConfiguration, stepContext);
        this.input = input;
    }

    @Override
    protected String run() throws IOException, InterruptedException, SignPathStepFailedException {
        TaskListener listener = getRequired(TaskListener.class);
        PrintStream logger = listener.getLogger();

        logger.printf("Submitting signing request for organization: %s (waiting for completion: %s)%n", input.getOrganizationId(), input.getWaitForCompletion());

        logger.printf("[PARAM] organizationId: %s%n", input.getOrganizationId());
        logger.printf("[PARAM] projectSlug: %s%n", input.getProjectSlug());
        logger.printf("[PARAM] signingPolicySlug: %s%n", input.getSigningPolicySlug());
        if (input.getArtifactConfigurationSlug() != null && !input.getArtifactConfigurationSlug().isEmpty()) {
            logger.printf("[PARAM] artifactConfigurationSlug: %s%n", input.getArtifactConfigurationSlug());
        }
        if (input.hasArtifactRetrievalUrl()) {
            logger.printf("[PARAM] inputArtifactRetrievalUrl: %s%n", input.getInputArtifactRetrievalUrl());
            if (input.getInputArtifactRetrievalHttpHeaders() != null && !input.getInputArtifactRetrievalHttpHeaders().isEmpty()) {
                logger.printf("[PARAM] inputArtifactRetrievalHttpHeaders keys: %s%n",
                        String.join(", ", input.getInputArtifactRetrievalHttpHeaders().keySet()));
            }
        }

        try {
            ConnectorClient connectorClient = createConnectorClient(input.getApiTokenCredentialId(), logger);

            // Resolve the build identity so the connector can locate the build and its archived artifacts.
            Run<?, ?> run = getRequired(Run.class);
            String jobFullName = run.getParent().getFullName();
            int buildNumber = run.getNumber();
            logger.printf("[PARAM] jobFullName: %s%n", jobFullName);
            logger.printf("[PARAM] buildNumber: %d%n", buildNumber);

            // Resolve the artifact in the agent workspace
            FilePath workspace = getRequired(FilePath.class);

            FilePath artifactFilePath = workspace.child(input.getInputArtifactPath());
            if (!artifactFilePath.exists()) {
                throw new ArtifactNotFoundException(String.format(
                        "The artifact at path '%s' was not found in the workspace.", input.getInputArtifactPath()));
            }

            // Compute SHA-256 hash on the agent
            logger.println("Computing SHA-256 hash of artifact on agent...");
            String sha256Base64 = artifactFilePath.act(new ComputeArtifactHashCallable());

            // Archive the .sha256 sidecar (base64-encoded hash) so the connector can read the expected hash.
            String sha256ArtifactPath = input.getInputArtifactPath() + ".sha256";
            try (TemporaryFile hashFile = new TemporaryFile(sha256ArtifactPath)) {
                Files.writeString(hashFile.getFile().toPath(), sha256Base64);
                new ArtifactFileManager(Jenkins.get().getFingerprintMap(), run, getRequired(Launcher.class), listener)
                        .storeArtifact(hashFile, sha256ArtifactPath);
            }
            logger.println("SHA-256 hash file archived: " + sha256ArtifactPath);

            ConnectorSigningRequestModel model = ConnectorSigningRequestModel.builder()
                    .organizationId(input.getOrganizationId())
                    .jobFullName(jobFullName)
                    .buildNumber(buildNumber)
                    .sha256ArtifactPath(sha256ArtifactPath)
                    .projectSlug(input.getProjectSlug())
                    .artifactConfigurationSlug(input.getArtifactConfigurationSlug())
                    .signingPolicySlug(input.getSigningPolicySlug())
                    .description(input.getDescription())
                    .parameters(input.getParameters())
                    .inputArtifactRetrievalUrl(input.getInputArtifactRetrievalUrl())
                    .inputArtifactRetrievalHttpHeaders(input.getInputArtifactRetrievalHttpHeaders())
                    .build();

            if (input.hasArtifactRetrievalUrl()) {
                logger.printf("Submitting signing request with artifact retrieval URL '%s'...%n", input.getInputArtifactRetrievalUrl());
            } else {
                logger.println("Submitting signing request...");
            }

            SubmitSigningRequestResult submitResult = connectorClient.submitSigningRequest(model);
            UUID signingRequestId = submitResult.getSigningRequestId();
            String webLink = submitResult.getWebLink();

            if (webLink != null && !webLink.isEmpty()) {
                logger.printf("Signing request URL: %s%n", webLink);
            } else {
                logger.println("WARNING: Signing request URL was not provided by the server.");
            }

            // In retrieval-link mode SignPath downloads the artifact itself,
            // otherwise the plugin uploads it to the connector.
            if (!input.hasArtifactRetrievalUrl()) {
                logger.printf("Uploading unsigned artifact '%s'...%n", input.getInputArtifactPath());
                // The artifact may live on a remote agent, so it is copied to a temporary file on the
                // controller from where it can be uploaded.
                try (TemporaryFile unsignedArtifact = new TemporaryFile(input.getInputArtifactPath())) {
                    try (InputStream unsignedArtifactStream = artifactFilePath.read()) {
                        unsignedArtifact.copyFrom(unsignedArtifactStream);
                    }
                    connectorClient.uploadUnsignedArtifact(
                            input.getOrganizationId(),
                            signingRequestId,
                            unsignedArtifact.getFile());
                }
            }

            // the step validates that outputArtifactPath is only set together with waitForCompletion
            if (input.getWaitForCompletion()) {
                connectorClient.waitForFinalSigningRequestStatus(input.getOrganizationId(), signingRequestId);

                if (input.hasOutputArtifactPath()) {
                    downloadSignedArtifact(connectorClient, input.getOrganizationId(), signingRequestId, workspace, input.getOutputArtifactPath());
                }

                logger.println("Signing step succeeded");
            }

            return signingRequestId.toString();
        } catch (SecretNotFoundException | ConnectorException |
                 ArtifactNotFoundException | IOException | InterruptedException ex) {
            logger.printf("%nSigning step failed: %s%n", ex.getMessage());
            throw new SignPathStepFailedException("Signing step failed: " + ex.getMessage(), ex);
        }
    }
}
