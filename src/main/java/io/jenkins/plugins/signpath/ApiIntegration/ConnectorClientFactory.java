package io.jenkins.plugins.signpath.ApiIntegration;

import hudson.util.Secret;
import jenkins.model.Jenkins;

import java.io.PrintStream;

/**
 * @see IConnectorClientFactory
 */
public class ConnectorClientFactory implements IConnectorClientFactory {
    private final ApiConfiguration apiConfiguration;
    private final PrintStream logger;

    public ConnectorClientFactory(ApiConfiguration apiConfiguration, PrintStream logger) {
        this.apiConfiguration = apiConfiguration;
        this.logger = logger;
    }

    @Override
    public IConnectorClient create(Secret apiToken) {
        return new ConnectorClient(apiConfiguration, apiToken.getPlainText(), buildUserAgent(), logger);
    }

    private static String buildUserAgent() {
        return String.format("SignPath.Plugins.Jenkins/%1$s (OpenJDK %2$s; Jenkins %3$s)",
                ConnectorClientFactory.class.getPackage().getImplementationVersion(),
                System.getProperty("java.version"),
                Jenkins.getVersion());
    }
}
