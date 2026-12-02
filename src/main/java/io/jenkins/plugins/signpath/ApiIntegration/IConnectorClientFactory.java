package io.jenkins.plugins.signpath.ApiIntegration;

import hudson.util.Secret;

/**
 * A factory that creates a ConnectorClient that is bound to the given API token
 */
public interface IConnectorClientFactory {
    /**
     * Creates a ConnectorClient that uses the API token for authenticating against the SignPath Pipeline Connector
     *
     * @param apiToken the SignPath API token
     * @return the created client
     */
    IConnectorClient create(Secret apiToken);
}
