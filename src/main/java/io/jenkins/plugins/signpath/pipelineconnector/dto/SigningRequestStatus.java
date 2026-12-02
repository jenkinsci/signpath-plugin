package io.jenkins.plugins.signpath.pipelineconnector.dto;

import com.fasterxml.jackson.annotation.JsonEnumDefaultValue;

public enum SigningRequestStatus {
    InProgress,
    WaitingForApproval,
    Completed,
    Failed,
    Denied,
    Canceled,
    /// A status that is not known to this version of the plugin
    @JsonEnumDefaultValue
    Unknown
}
