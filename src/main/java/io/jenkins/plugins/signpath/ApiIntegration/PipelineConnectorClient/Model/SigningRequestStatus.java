package io.jenkins.plugins.signpath.ApiIntegration.PipelineConnectorClient.Model;

/**
 * 
 * @author robert.benak
 */
public enum SigningRequestStatus {
    InProgress,
    WaitingForApproval,
    Completed,
    Failed,
    Denied,
    Canceled
}
