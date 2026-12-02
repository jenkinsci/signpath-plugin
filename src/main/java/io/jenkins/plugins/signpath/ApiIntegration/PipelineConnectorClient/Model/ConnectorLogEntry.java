package io.jenkins.plugins.signpath.ApiIntegration.PipelineConnectorClient.Model;

import com.squareup.moshi.Json;
import lombok.Getter;
import lombok.Setter;

/**
 * A single build-log entry returned by the SignPath Pipeline Connector alongside a submit result.
 */
@Getter
@Setter
public class ConnectorLogEntry {

    @Json(name = "level")
    private String level;

    @Json(name = "message")
    private String message;
}
