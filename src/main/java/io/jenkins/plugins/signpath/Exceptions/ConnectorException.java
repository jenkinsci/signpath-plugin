package io.jenkins.plugins.signpath.Exceptions;

import io.jenkins.plugins.signpath.ApiIntegration.IConnectorClient;

/**
 * Occurs when the
 *
 * @see IConnectorClient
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
