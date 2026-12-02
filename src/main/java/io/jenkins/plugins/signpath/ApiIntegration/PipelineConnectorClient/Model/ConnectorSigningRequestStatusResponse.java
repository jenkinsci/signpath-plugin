package io.jenkins.plugins.signpath.ApiIntegration.PipelineConnectorClient.Model;

import com.squareup.moshi.Json;
import lombok.Getter;
import lombok.Setter;

/**
 * Status of a signing request as reported by the SignPath Pipeline Connector
 * ({@code GET /Jenkins/{endpointSlug}/{organizationId}/SigningRequests/{signingRequestId}/Status}).
 * Property names match the connector's PascalCase JSON contract.
 */
@Getter
@Setter
public class ConnectorSigningRequestStatusResponse {

    @Json(name = "status")
    private SigningRequestStatus status;

    @Json(name = "isFinalStatus")
    private boolean isFinalStatus;

    @Json(name = "webLink")
    private String webLink;

}
