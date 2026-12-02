package io.jenkins.plugins.signpath.artifacts;

import hudson.model.Fingerprint;
import io.jenkins.plugins.signpath.common.TemporaryFile;
import io.jenkins.plugins.signpath.testutils.ArtifactUtil;
import io.jenkins.plugins.signpath.testutils.SignPathJenkinsRule;
import io.jenkins.plugins.signpath.testutils.Some;
import io.jenkins.plugins.signpath.testutils.TemporaryFileUtil;
import org.jenkinsci.plugins.workflow.job.WorkflowJob;
import org.jenkinsci.plugins.workflow.job.WorkflowRun;
import org.junit.Rule;
import org.junit.experimental.theories.DataPoints;
import org.junit.experimental.theories.FromDataPoints;
import org.junit.experimental.theories.Theories;
import org.junit.experimental.theories.Theory;
import org.junit.function.ThrowingRunnable;
import org.junit.runner.RunWith;

import static org.junit.Assert.*;

@RunWith(Theories.class)
public class ArtifactFileManagerTest {
    @Rule
    public final SignPathJenkinsRule j = new SignPathJenkinsRule();

    @DataPoints("allFileNames")
    public static String[][] allFileNames() {
        return new String[][]{
                new String[]{"some.exe", "some.exe", "some.exe"},
                new String[]{"subfolder/my.dll", "subfolder/my.dll", "my.dll"},
                new String[]{"subfolder/my.dll", "subfolder/my.dll/", "my.dll"},
                new String[]{"subfolder\\my.dll", "subfolder/my.dll", "my.dll"}
        };
    }

    @Theory
    public void storeArtifact_archivesTheArtifact(@FromDataPoints("allFileNames") String[] fileNames) throws Exception {
        String fileNameToStore = fileNames[0];
        String archivedPath = fileNames[1];

        WorkflowRun run = runJob();
        byte[] artifactContent = Some.bytes();

        try (TemporaryFile artifact = TemporaryFileUtil.create(artifactContent)) {
            // ACT
            newArtifactFileManager(run).storeArtifact(artifact, fileNameToStore);
        }

        // ASSERT
        assertArrayEquals(artifactContent, ArtifactUtil.readArtifact(run, archivedPath.replaceAll("/$", "")));
    }

    @Theory
    public void storeArtifact_createsFingerprint(@FromDataPoints("allFileNames") String[] fileNames) throws Exception {
        String fileNameToStore = fileNames[1];
        String expectedFileName = fileNames[2];

        WorkflowRun run = runJob();
        TemporaryFile artifact = TemporaryFileUtil.create(Some.bytes());

        // ACT
        newArtifactFileManager(run).storeArtifact(artifact, fileNameToStore);

        // ASSERT
        String expectedHash = TemporaryFileUtil.getDigestAndDispose(artifact);
        Fingerprint fingerprint = j.jenkins.getFingerprintMap().get(expectedHash);
        assertNotNull(fingerprint);
        assertEquals(expectedFileName, fingerprint.getFileName());
        assertEquals(expectedHash, fingerprint.getHashString());
    }

    @Theory
    public void storeArtifact_inParent_throws() throws Exception {
        WorkflowRun run = runJob();
        TemporaryFile artifact = TemporaryFileUtil.create(Some.bytes());

        // ACT
        ThrowingRunnable act = () -> newArtifactFileManager(run).storeArtifact(artifact, "../Please store me in parent.txt");

        // ASSERT
        Throwable ex = assertThrows(IllegalArgumentException.class, act);
        assertEquals("targetArtifactPath cannot be in parent directory.", ex.getMessage());
        artifact.close();
    }

    private WorkflowRun runJob() throws Exception {
        WorkflowJob workflowJob = j.createWorkflow("SignPath", "");
        return j.assertBuildStatusSuccess(workflowJob.scheduleBuild2(0));
    }

    private ArtifactFileManager newArtifactFileManager(WorkflowRun run) throws Exception {
        return new ArtifactFileManager(j.jenkins.getFingerprintMap(), run, j.createLocalLauncher(), j.createTaskListener());
    }
}
