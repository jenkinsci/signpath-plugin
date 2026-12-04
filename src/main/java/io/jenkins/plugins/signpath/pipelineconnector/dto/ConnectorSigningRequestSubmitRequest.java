package io.jenkins.plugins.signpath.pipelineconnector.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Getter;
import lombok.Setter;

import java.util.List;
import java.util.Map;

/**
 * Request body for submitting a signing request to the SignPath Pipeline Connector's
 * build-system route (e.g. {@code POST /Jenkins/{endpointSlug}/{organizationId}/SigningRequests}).
 * Property names match the connector's PascalCase JSON contract.
 */
@Getter
@Setter
public class ConnectorSigningRequestSubmitRequest {

    @JsonProperty("JobFullName")
    private String jobFullName;

    @JsonProperty("BuildNumber")
    private int buildNumber;

    @JsonProperty("Sha256ArtifactPath")
    private String sha256ArtifactPath;

    @JsonProperty("SignPathProjectSlug")
    private String signPathProjectSlug;

    @JsonProperty("SignPathSigningPolicySlug")
    private String signPathSigningPolicySlug;

    @JsonProperty("SignPathArtifactConfigurationSlug")
    private String signPathArtifactConfigurationSlug;

    @JsonProperty("SigningRequestDescription")
    private String signingRequestDescription;

    @JsonProperty("InputArtifactRetrievalUrl")
    private String inputArtifactRetrievalUrl;

    @JsonProperty("InputArtifactRetrievalHttpHeaders")
    private Map<String, String> inputArtifactRetrievalHttpHeaders;

    @JsonProperty("Parameters")
    private List<ConnectorUserDefinedParameter> parameters;
}
