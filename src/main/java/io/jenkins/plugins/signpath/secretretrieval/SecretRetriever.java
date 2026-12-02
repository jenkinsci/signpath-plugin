package io.jenkins.plugins.signpath.secretretrieval;

import com.cloudbees.plugins.credentials.CredentialsMatchers;
import com.cloudbees.plugins.credentials.CredentialsProvider;
import com.cloudbees.plugins.credentials.CredentialsScope;
import hudson.util.Secret;
import io.jenkins.plugins.signpath.exceptions.SecretNotFoundException;
import jenkins.model.Jenkins;
import org.jenkinsci.plugins.plaincredentials.StringCredentials;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Retrieves secret text credentials with the
 * @see CredentialsProvider
 * (this plugin is installed by default on Jenkins)
 */
public class SecretRetriever {
    private final Jenkins jenkins;

    public SecretRetriever(Jenkins jenkins) {
        this.jenkins = jenkins;
    }

    /**
     * Retrieves the secret with the given ID
     *
     * @param id            the secret ID (as configured in the UI)
     * @param allowedScopes the scopes the credential may have, any scope if empty
     * @return the secret
     * @throws SecretNotFoundException if the secret is not found or has another scope
     */
    public Secret retrieveSecret(String id, CredentialsScope[] allowedScopes) throws SecretNotFoundException {
        List<StringCredentials> credentials =
                // authentication: null => SYSTEM, but with no warnings for using deprecated fields
                CredentialsProvider.lookupCredentialsInItemGroup(StringCredentials.class, jenkins, null, Collections.emptyList());
        StringCredentials credential = CredentialsMatchers.firstOrNull(credentials, CredentialsMatchers.withId(id));

        if (credential == null) {
            throw new SecretNotFoundException(String.format("The secret '%s' could not be found in the credential store.", id));
        }

        CredentialsScope credentialScope = credential.getScope();
        if (allowedScopes.length > 0 && !Arrays.asList(allowedScopes).contains(credentialScope)) {
            String scopeName = credentialScope == null ? "<null>" : credentialScope.getDisplayName();
            String allowedScopeNames = Arrays.stream(allowedScopes)
                    .map(CredentialsScope::getDisplayName)
                    .collect(Collectors.joining("' or '"));

            throw new SecretNotFoundException(
                    String.format("The secret '%s' was configured with scope '%s' but needs to be in scope(s) '%s'.",
                            id, scopeName, allowedScopeNames));
        }

        return credential.getSecret();
    }
}
