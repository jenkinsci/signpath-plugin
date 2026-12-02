package io.jenkins.plugins.signpath.TestUtils;

import hudson.model.Run;
import jenkins.util.VirtualFile;

import java.io.IOException;
import java.io.InputStream;

public class ArtifactUtil {

    /// The content of an archived artifact of the run, or null if it was not archived
    public static byte[] readArtifact(Run<?, ?> run, String artifactPath) throws IOException {
        VirtualFile artifact = run.getArtifactManager().root().child(artifactPath);
        if (!artifact.exists()) {
            return null;
        }

        try (InputStream in = artifact.open()) {
            return in.readAllBytes();
        }
    }
}
