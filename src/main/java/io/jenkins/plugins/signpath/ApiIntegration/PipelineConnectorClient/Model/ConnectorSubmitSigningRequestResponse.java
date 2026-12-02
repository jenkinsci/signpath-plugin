package io.jenkins.plugins.signpath.ApiIntegration.PipelineConnectorClient.Model;

import com.squareup.moshi.Json;
import lombok.Getter;

import java.util.List;

/**
 * Response body returned by the SignPath Pipeline Connector after submitting a signing request.
 * On success the connector returns HTTP 201 with the signing request id and web url; validation
 * findings or errors are returned with HTTP 400 (and surfaced by the HTTP client as an exception).
 * Property names match the connector's PascalCase JSON contract. Unknown properties
 * (e.g. {@code ValidationResult}, {@code SignPathApiBaseUrl}) are ignored by Moshi.
 */
@Getter
public class ConnectorSubmitSigningRequestResponse {

    @Json(name = "signingRequestId")
    private String signingRequestId;

    @Json(name = "signingRequestUrl")
    private String signingRequestUrl;

    @Json(name = "error")
    private String error;

    @Json(name = "logs")
    private List<ConnectorLogEntry> logs;
}
