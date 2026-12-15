package io.jenkins.plugins.signpath.pipelineconnector.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Getter;

import java.util.List;

/**
 * Response body returned by the SignPath Pipeline Connector after submitting a signing request.
 * On success the connector returns HTTP 201 with the signing request id and web url; validation
 * findings or errors are returned with HTTP 400 (and surfaced by the HTTP client as an exception).
 * Property names match the connector's PascalCase JSON contract. Unknown properties
 * (e.g. {@code ValidationResult}, {@code SignPathApiBaseUrl}) are ignored.
 */
@Getter
public class ConnectorSubmitSigningRequestResponse {

    @JsonProperty("signingRequestId")
    private String signingRequestId;

    @JsonProperty("signingRequestUrl")
    private String signingRequestUrl;

    @JsonProperty("error")
    private String error;

    @JsonProperty("logs")
    private List<ConnectorLogEntry> logs;
}
