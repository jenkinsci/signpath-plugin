package io.jenkins.plugins.signpath.artifacts;

import hudson.FilePath;
import hudson.remoting.VirtualChannel;
import org.jenkinsci.remoting.RoleChecker;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.security.DigestOutputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;

/**
 * A {@link FilePath.FileCallable} that runs on the agent and computes the Base64 encoded SHA-256 hash of the artifact file.
 */
public class ComputeArtifactHashCallable implements FilePath.FileCallable<String> {
    private static final long serialVersionUID = 1L;

    @Override
    public void checkRoles(RoleChecker checker) {
        // No role restrictions: this callable only reads file content and computes a hash
    }

    @Override
    public String invoke(File artifact, VirtualChannel channel) throws IOException {
        MessageDigest sha256;
        try {
            sha256 = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("Every Java platform supports SHA-256", ex);
        }

        try (InputStream in = Files.newInputStream(artifact.toPath());
             OutputStream digest = new DigestOutputStream(OutputStream.nullOutputStream(), sha256)) {
            in.transferTo(digest);
        }

        return Base64.getEncoder().encodeToString(sha256.digest());
    }
}
