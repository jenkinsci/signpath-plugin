package io.jenkins.plugins.signpath.Artifacts;

import hudson.FilePath;
import hudson.Launcher;
import hudson.Util;
import hudson.model.FingerprintMap;
import hudson.model.Run;
import hudson.model.TaskListener;
import io.jenkins.plugins.signpath.Common.TemporaryFile;
import jenkins.util.BuildListenerAdapter;

import java.io.IOException;
import java.util.Map;

/**
 * Archives files as artifacts of a build
 */
public class ArtifactFileManager {
    private final FingerprintMap fingerprintMap;
    private final Run<?, ?> run;
    private final Launcher launcher;
    private final TaskListener listener;

    public ArtifactFileManager(FingerprintMap fingerprintMap, Run<?, ?> run, Launcher launcher, TaskListener listener) {
        this.fingerprintMap = fingerprintMap;
        this.run = run;
        this.launcher = launcher;
        this.listener = listener;
    }

    /**
     * Archives the file as an artifact of the build and creates its fingerprint
     *
     * @param artifact           the file to archive
     * @param targetArtifactPath the artifact path in the "Jenkins-Format" i.e. abc/def/new.exe
     */
    public void storeArtifact(TemporaryFile artifact, String targetArtifactPath) throws IOException, InterruptedException {
        if (targetArtifactPath.contains("..")) {
            throw new IllegalArgumentException("targetArtifactPath cannot be in parent directory.");
        }

        String normalizedArtifactPath = targetArtifactPath.replace('\\', '/').replaceAll("^/+|/+$", "");
        run.pickArtifactManager().archive(
                new FilePath(artifact.getFile().getParentFile()),
                launcher,
                BuildListenerAdapter.wrap(listener),
                Map.of(normalizedArtifactPath, artifact.getFile().getName()));

        fingerprintMap.getOrCreate(run, TemporaryFile.getFileName(normalizedArtifactPath), Util.getDigestOf(artifact.getFile()));
    }
}
