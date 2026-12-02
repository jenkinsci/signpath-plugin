package io.jenkins.plugins.signpath;

import java.util.Map;
import java.util.UUID;

/**
 * The validated input of the
 *
 * @see io.jenkins.plugins.signpath.SubmitSigningRequestStep
 */
public record SubmitSigningRequestStepInput(UUID organizationId,
                                            String apiTokenCredentialId,
                                            String projectSlug,
                                            String artifactConfigurationSlug,
                                            String signingPolicySlug,
                                            String inputArtifactPath,
                                            String description,
                                            String outputArtifactPath,
                                            Map<String, String> parameters,
                                            boolean waitForCompletion,
                                            String inputArtifactRetrievalUrl,
                                            Map<String, String> inputArtifactRetrievalHttpHeaders) {

    public boolean hasOutputArtifactPath() {
        return outputArtifactPath != null && !outputArtifactPath.isEmpty();
    }

    public boolean hasArtifactRetrievalUrl() {
        return inputArtifactRetrievalUrl != null && !inputArtifactRetrievalUrl.isEmpty();
    }
}
