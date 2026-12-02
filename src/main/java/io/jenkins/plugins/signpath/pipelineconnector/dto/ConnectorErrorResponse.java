package io.jenkins.plugins.signpath.pipelineconnector.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

/**
 * Body of a failed connector response: the connector error (400) or problem details (e.g. 404 for an unknown endpoint)
 */
public record ConnectorErrorResponse(@JsonProperty("error") String error,
                                     @JsonProperty("detail") String detail,
                                     @JsonProperty("validationResult") ValidationResult validationResult) {

    public record ValidationResult(@JsonProperty("errors") List<ValidationError> errors) {
    }

    public record ValidationError(@JsonProperty("error") String error, @JsonProperty("howToFix") String howToFix) {
    }
}
