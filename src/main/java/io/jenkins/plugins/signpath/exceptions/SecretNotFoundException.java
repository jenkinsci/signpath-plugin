package io.jenkins.plugins.signpath.exceptions;

import io.jenkins.plugins.signpath.secretretrieval.SecretRetriever;

/**
 * Occurs when the
 *
 * @see SecretRetriever
 * cannot find a given secret
 */
public class SecretNotFoundException extends Exception {
    public SecretNotFoundException(String message) {
        super(message);
    }
}
