package io.jenkins.plugins.signpath.pipelineconnector.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * A single user-defined signing-request parameter (name/value pair) as expected by the SignPath
 * Pipeline Connector. Property names match the connector's PascalCase JSON contract.
 */
@Getter
@AllArgsConstructor
public class ConnectorUserDefinedParameter {

    @JsonProperty("Name")
    private String name;

    @JsonProperty("Value")
    private String value;
}
