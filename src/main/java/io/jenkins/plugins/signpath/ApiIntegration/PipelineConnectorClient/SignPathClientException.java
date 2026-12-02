package io.jenkins.plugins.signpath.ApiIntegration.PipelineConnectorClient;

/**
 *
 * @author volodymyr.bobko
 */
public class SignPathClientException extends RuntimeException {
    
    public SignPathClientException(String errorMessage, Throwable err) {
        super(errorMessage, err);
    }
    
    public SignPathClientException(String errorMessage) {
        super(errorMessage);
    }

}
