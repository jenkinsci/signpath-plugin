package io.jenkins.plugins.signpath.exceptions;

import io.jenkins.plugins.signpath.apiintegration.ConnectorClient;

/**
 * Occurs when the
 *
 * @see ConnectorClient
 * failed to call the SignPath Pipeline Connector
 */
public class ConnectorException extends Exception {
    public ConnectorException(String message) {
        super(message);
    }

    public ConnectorException(String message, Throwable cause) {
        super(message, cause);
    }
}
