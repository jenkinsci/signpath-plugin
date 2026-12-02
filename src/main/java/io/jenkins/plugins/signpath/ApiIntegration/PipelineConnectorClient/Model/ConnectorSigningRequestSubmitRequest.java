package io.jenkins.plugins.signpath.ApiIntegration.PipelineConnectorClient.Model;

import com.squareup.moshi.Json;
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

    @Json(name = "JobFullName")
    private String jobFullName;

    @Json(name = "BuildNumber")
    private int buildNumber;

    @Json(name = "Sha256ArtifactPath")
    private String sha256ArtifactPath;

    @Json(name = "SignPathProjectSlug")
    private String signPathProjectSlug;

    @Json(name = "SignPathSigningPolicySlug")
    private String signPathSigningPolicySlug;

    @Json(name = "SignPathArtifactConfigurationSlug")
    private String signPathArtifactConfigurationSlug;

    @Json(name = "SigningRequestDescription")
    private String signingRequestDescription;

    @Json(name = "InputArtifactRetrievalUrl")
    private String inputArtifactRetrievalUrl;

    @Json(name = "InputArtifactRetrievalHttpHeaders")
    private Map<String, String> inputArtifactRetrievalHttpHeaders;

    @Json(name = "Parameters")
    private List<ConnectorUserDefinedParameter> parameters;
}
