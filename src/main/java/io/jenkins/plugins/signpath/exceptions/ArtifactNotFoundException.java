package io.jenkins.plugins.signpath.exceptions;

/**
 * Thrown when the
 *
 * @see io.jenkins.plugins.signpath.artifacts.ArtifactFileManager
 * does not find a given artifact
 */
public class ArtifactNotFoundException extends Exception {
    public ArtifactNotFoundException(String message) {
        super(message);
    }
}
