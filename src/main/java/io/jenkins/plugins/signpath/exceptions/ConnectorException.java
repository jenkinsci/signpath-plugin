package io.jenkins.plugins.signpath.exceptions;

import hudson.AbortException;
import io.jenkins.plugins.signpath.pipelineconnector.ConnectorClient;

/**
 * Occurs when the
 *
 * @see ConnectorClient
 * failed to call the SignPath Pipeline Connector. As an {@link AbortException}, it fails the build with its message
 * and without a stack trace.
 */
public class ConnectorException extends AbortException {
    public ConnectorException(String message) {
        super(message);
    }

    public ConnectorException(String message, Throwable cause) {
        super(message);
        initCause(cause);
    }
}
