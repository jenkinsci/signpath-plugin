package io.jenkins.plugins.signpath;

import hudson.Extension;
import hudson.ExtensionList;
import hudson.util.FormValidation;
import jenkins.model.GlobalConfiguration;
import lombok.Getter;
import org.kohsuke.stapler.DataBoundSetter;
import org.kohsuke.stapler.QueryParameter;

import java.net.MalformedURLException;
import java.net.URI;
import java.net.URL;
import java.util.UUID;

@Getter
@Extension
public class SignPathPluginGlobalConfiguration extends GlobalConfiguration {

    // URL of the SignPath Pipeline Connector (the plugin no longer talks to the SignPath Application directly).
    private String connectorURL;

    // the fields below are default values which might be overridden at the pipeline level
    private String connectorEndpointSlug;
    private String organizationId;

    public SignPathPluginGlobalConfiguration() {
        load();
    }

    public static SignPathPluginGlobalConfiguration get() {
        return ExtensionList.lookupSingleton(SignPathPluginGlobalConfiguration.class);
    }

    // ConnectorURL

    @DataBoundSetter
    public void setConnectorURL(String url) {
        this.connectorURL = url;
        save();
    }

    public FormValidation doCheckConnectorURL(@QueryParameter String value) {
        if (value == null || value.trim().isEmpty()) {
            return FormValidation.error("Connector URL is required.");
        }

        return isValidUrl(value) ? FormValidation.ok() : FormValidation.error("Connector URL must be a valid url.");
    }

    // ConnectorEndpointSlug

    @DataBoundSetter
    public void setConnectorEndpointSlug(String connectorEndpointSlug) {
        this.connectorEndpointSlug = connectorEndpointSlug;
        save();
    }

    // OrganizationId

    @DataBoundSetter
    public void setOrganizationId(String organizationId) {
        this.organizationId = organizationId;
        save();
    }

    public FormValidation doCheckOrganizationId(@QueryParameter String value) {
        if (value == null || value.trim().isEmpty()) {
            return FormValidation.ok();
        }

        return isValidUUID(value) ? FormValidation.ok() : FormValidation.error("Default organization ID must be a valid uuid.");
    }

    static boolean isValidUUID(String input) {
        try {
            UUID.fromString(input);
            return true;
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }

    static boolean isValidUrl(String input) {
        try {
            toUrl(input);
            return true;
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }

    /// @throws IllegalArgumentException if the input is not a valid absolute URL
    static URL toUrl(String input) {
        try {
            return URI.create(input).toURL();
        } catch (MalformedURLException ex) {
            throw new IllegalArgumentException(ex.getMessage(), ex);
        }
    }
}
