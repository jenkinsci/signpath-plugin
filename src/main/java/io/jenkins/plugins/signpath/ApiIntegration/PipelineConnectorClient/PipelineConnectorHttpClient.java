package io.jenkins.plugins.signpath.ApiIntegration.PipelineConnectorClient;

import com.squareup.moshi.JsonAdapter;
import com.squareup.moshi.Moshi;
import io.jenkins.plugins.signpath.ApiIntegration.PipelineConnectorClient.Model.ConnectorSigningRequestStatusResponse;
import io.jenkins.plugins.signpath.ApiIntegration.PipelineConnectorClient.Model.ConnectorSigningRequestSubmitRequest;
import io.jenkins.plugins.signpath.ApiIntegration.PipelineConnectorClient.Model.ConnectorSubmitSigningRequestResponse;
import io.jenkins.plugins.signpath.Common.SignPathClientSimpleLogger;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.Duration;

import okhttp3.HttpUrl;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * HTTP client for the SignPath Pipeline Connector routes. This talks to the connector (not the SignPath
 * Application API directly); the connector pulls the artifact and computes the pipeline/origin data from
 * the build system itself and forwards the request to the SignPath Application. Authentication is the
 * SignPath API token only (Bearer), sent on the Authorization header.
 */
public class PipelineConnectorHttpClient {

    private final String connectorBaseUrl;
    private final PipelineConnectorClientSettings settings;
    private final SignPathClientSimpleLogger logger;

    private final OkHttpClient defaultHttpClient;
    private final OkHttpClient uploadAndDownloadHttpClient;
    private final Duration serviceUnavailableTimeout;

    public PipelineConnectorHttpClient(
            String connectorBaseUrl,
            SignPathClientSimpleLogger logger,
            PipelineConnectorClientSettings settings,
            int defaultRequestTimeout
    ) {
        this.connectorBaseUrl = connectorBaseUrl;
        this.logger = logger;
        this.settings = settings;

        logger.log("User agent: " + settings.getUserAgent());

        this.serviceUnavailableTimeout = Duration.ofSeconds(settings.getServiceUnavailableTimeoutInSeconds()); // for all retries
        this.defaultHttpClient = createHttpClient(Duration.ofSeconds(defaultRequestTimeout), serviceUnavailableTimeout);
        this.uploadAndDownloadHttpClient = createHttpClient(Duration.ofSeconds(settings.getUploadAndDownloadRequestTimeoutInSeconds()), serviceUnavailableTimeout);
    }

    private static OkHttpClient createHttpClient(Duration requestTimeout, Duration callTimeout) {
        return new OkHttpClient.Builder()
                .connectTimeout(requestTimeout)
                .readTimeout(requestTimeout)
                .writeTimeout(requestTimeout)
                .callTimeout(callTimeout)
                .build();
    }

    public ConnectorSubmitSigningRequestResponse submitSigningRequestHttp(
            String apiToken,
            String buildSystemType,
            String endpointSlug,
            String organizationId,
            ConnectorSigningRequestSubmitRequest submitRequest) {

        String url = String.format("%s/%s/%s/SigningRequests", buildSystemType, endpointSlug, organizationId);

        Moshi moshi = new Moshi.Builder().build();
        JsonAdapter<ConnectorSigningRequestSubmitRequest> requestAdapter = moshi.adapter(ConnectorSigningRequestSubmitRequest.class);
        String requestJson = requestAdapter.toJson(submitRequest);

        RequestBody requestBody = RequestBody.create(MediaType.parse("application/json; charset=utf-8"), requestJson);

        Request request = new Request.Builder()
                .url(this.connectorBaseUrl + url)
                .addHeader("Authorization", bearerAuthorizationHeaderValue(apiToken))
                .addHeader("User-Agent", this.settings.getUserAgent())
                .post(requestBody)
                .build();

        okhttp3.Response response = send(uploadAndDownloadHttpClient, request);
        ConnectorSubmitSigningRequestResponse submitResponse = new ConnectorSubmitSigningRequestResponse();
        ResponseBody responseBody = response.body();
        if (response.isSuccessful() && responseBody != null) {
            try {
                JsonAdapter<ConnectorSubmitSigningRequestResponse> jsonAdapter = moshi.adapter(ConnectorSubmitSigningRequestResponse.class).lenient();
                submitResponse = jsonAdapter.fromJson(responseBody.string());
            } catch (IOException ex) {
                logger.log(ex.getMessage(), ex);
            }
        }
        return submitResponse;
    }

    public ConnectorSigningRequestStatusResponse getSigningRequestStatusHttp(
            String apiToken,
            String buildSystemType,
            String endpointSlug,
            String organizationId,
            String signingRequestId) {

        String url = String.format("%s/%s/%s/SigningRequests/%s/Status",
                buildSystemType, endpointSlug, organizationId, signingRequestId);

        Request request = new Request.Builder()
                .url(this.connectorBaseUrl + url)
                .addHeader("Authorization", bearerAuthorizationHeaderValue(apiToken))
                .addHeader("User-Agent", this.settings.getUserAgent())
                .build();

        okhttp3.Response response = send(defaultHttpClient, request);
        ConnectorSigningRequestStatusResponse statusResponse = new ConnectorSigningRequestStatusResponse();
        ResponseBody responseBody = response.body();
        if (response.isSuccessful() && responseBody != null) {
            try {
                Moshi moshi = new Moshi.Builder().build();
                JsonAdapter<ConnectorSigningRequestStatusResponse> jsonAdapter = moshi.adapter(ConnectorSigningRequestStatusResponse.class).lenient();
                statusResponse = jsonAdapter.fromJson(responseBody.string());
            } catch (IOException ex) {
                logger.log(ex.getMessage(), ex);
            }
        }
        return statusResponse;
    }

    public void uploadUnsignedArtifactHttp(
            String apiToken,
            String buildSystemType,
            String endpointSlug,
            String organizationId,
            String signingRequestId,
            File artifact) {

        if (!artifact.isFile()) {
            throw new SignPathClientException(String.format("Artifact file '%s' does not exist", artifact.getAbsolutePath()));
        }

        String url = String.format("%s/%s/%s/SigningRequests/%s/UnsignedArtifact",
                buildSystemType, endpointSlug, organizationId, signingRequestId);

        HttpUrl parsedUrl = HttpUrl.parse(this.connectorBaseUrl + url);
        if (parsedUrl == null) {
            throw new SignPathClientException(String.format("Invalid connector URL: '%s'", this.connectorBaseUrl + url));
        }

        HttpUrl requestUrl = parsedUrl.newBuilder().build();

        RequestBody requestBody = RequestBody.create(MediaType.parse("application/octet-stream"), artifact);

        Request request = new Request.Builder()
                .url(requestUrl)
                .addHeader("Authorization", bearerAuthorizationHeaderValue(apiToken))
                .addHeader("User-Agent", this.settings.getUserAgent())
                .post(requestBody)
                .build();

        try (okhttp3.Response ignored = send(uploadAndDownloadHttpClient, request)) {
            // send() only returns successful responses, they have no content
        } catch (SignPathClientException ex) {
            logger.log(ex.getMessage(), ex);
            throw new SignPathClientException(String.format("Artifact upload error: %s", ex.getMessage()), ex);
        }
    }

    public void downloadSignedArtifactHttp(
            String apiToken,
            String buildSystemType,
            String endpointSlug,
            String organizationId,
            String signingRequestId,
            File artifactTargetFile) {

        String url = String.format("%s/%s/%s/SigningRequests/%s/SignedArtifact",
                buildSystemType, endpointSlug, organizationId, signingRequestId);

        Request request = new Request.Builder()
                .url(this.connectorBaseUrl + url)
                .addHeader("Authorization", bearerAuthorizationHeaderValue(apiToken))
                .addHeader("User-Agent", this.settings.getUserAgent())
                .build();

        try (okhttp3.Response response = send(uploadAndDownloadHttpClient, request)) {
            ResponseBody responseBody = response.body();
            if (responseBody == null) {
                throw new SignPathClientException("Artifact download error: no response body returned");
            }

            try (InputStream stream = responseBody.byteStream(); FileOutputStream outStream = new FileOutputStream(artifactTargetFile)) {
                stream.transferTo(outStream);
            }
        } catch (IOException ex) {
            logger.log(ex.getMessage(), ex);
            throw new SignPathClientException("Artifact download error", ex);
        }
    }

    private String formatResponseError(okhttp3.Response response) {
        logger.log("No success response.");
        String responseBody = "";

        try {
            ResponseBody body = response.body();
            if (body != null) {
                responseBody = body.string();
            }
        } catch (IOException ex) {
            logger.log(ex.getMessage(), ex);
        }

        String additionalReason = "";
        if (401 == response.code()) {
            additionalReason = " Did you provide the correct ApiToken?";
        }

        String serverMessage = "";
        if (!responseBody.isEmpty()) {
            serverMessage = " (Server reported the following message: '" + responseBody + "')";
        }

        return String.format("Error %1$s.%2$s%3$s", response.code(), additionalReason, serverMessage);
    }

    // the API token is validated by the PipelineConnectorClient
    private static String bearerAuthorizationHeaderValue(String apiToken) {
        return String.format("Bearer %s", apiToken);
    }

    /**
     * Executes the request with retries and returns the response if it is successful. Communication errors and
     * error responses are turned into a {@link SignPathClientException}.
     */
    private Response send(OkHttpClient httpClient, Request request) {
        Response response;
        try {
            // the build is stopped by interrupting the thread, RetryAndPolling handles interrupts itself
            response = RetryAndPolling.executeWithRetries(httpClient, request, serviceUnavailableTimeout, () -> false, logger);
        } catch (IOException ex) {
            throw new SignPathClientException("SignPath communication error.", ex);
        }

        if (!response.isSuccessful()) {
            String error = formatResponseError(response);
            response.close();
            throw new SignPathClientException(error);
        }

        return response;
    }
}
