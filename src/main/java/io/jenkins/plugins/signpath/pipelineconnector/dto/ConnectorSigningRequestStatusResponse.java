package io.jenkins.plugins.signpath.pipelineconnector.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Getter;

/**
 * Status of a signing request as reported by the SignPath Pipeline Connector
 * ({@code GET /Jenkins/{endpointSlug}/{organizationId}/SigningRequests/{signingRequestId}/Status}).
 */
@Getter
public class ConnectorSigningRequestStatusResponse {

    @JsonProperty("status")
    private SigningRequestStatus status;

    @JsonProperty("isFinalStatus")
    private boolean isFinalStatus;
}
