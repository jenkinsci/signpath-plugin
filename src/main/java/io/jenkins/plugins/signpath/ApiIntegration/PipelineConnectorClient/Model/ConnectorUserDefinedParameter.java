package io.jenkins.plugins.signpath.ApiIntegration.PipelineConnectorClient.Model;

import com.squareup.moshi.Json;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.Setter;

/**
 * A single user-defined signing-request parameter (name/value pair) as expected by the SignPath
 * Pipeline Connector. Property names match the connector's PascalCase JSON contract.
 */
@Getter
@Setter
@AllArgsConstructor
public class ConnectorUserDefinedParameter {

    @Json(name = "Name")
    private String name;

    @Json(name = "Value")
    private String value;
}
