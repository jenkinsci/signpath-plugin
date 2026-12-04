package io.jenkins.plugins.signpath.pipelineconnector.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Getter;

/**
 * A single build-log entry returned by the SignPath Pipeline Connector alongside a submit result.
 */
@Getter
public class ConnectorLogEntry {

    @JsonProperty("message")
    private String message;
}
