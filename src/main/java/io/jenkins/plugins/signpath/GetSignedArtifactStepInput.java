package io.jenkins.plugins.signpath;

import java.util.UUID;

/**
 * The validated input of the
 *
 * @see io.jenkins.plugins.signpath.GetSignedArtifactStep
 */
public record GetSignedArtifactStepInput(UUID organizationId,
                                         UUID signingRequestId,
                                         String apiTokenCredentialId,
                                         String outputArtifactPath) {
}
