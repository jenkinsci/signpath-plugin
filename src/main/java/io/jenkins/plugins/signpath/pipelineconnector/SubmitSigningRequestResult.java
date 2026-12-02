package io.jenkins.plugins.signpath.pipelineconnector;

import java.util.UUID;

/**
 * Result of submitting a signing request to the SignPath Pipeline Connector.
 */
public record SubmitSigningRequestResult(UUID signingRequestId, String webLink) {
}
