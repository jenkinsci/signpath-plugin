package io.jenkins.plugins.signpath.apiintegration;

import java.util.UUID;

/**
 * Result of submitting a signing request to the SignPath Pipeline Connector.
 */
public record SubmitSigningRequestResult(UUID signingRequestId, String webLink) {
}
