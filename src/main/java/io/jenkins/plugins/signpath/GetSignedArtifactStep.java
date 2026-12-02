package io.jenkins.plugins.signpath;

import edu.umd.cs.findbugs.annotations.NonNull;
import hudson.EnvVars;
import hudson.Extension;
import hudson.FilePath;
import hudson.Launcher;
import hudson.model.Run;
import hudson.model.TaskListener;
import io.jenkins.plugins.signpath.Exceptions.SignPathStepInvalidArgumentException;

import lombok.Getter;
import org.jenkinsci.plugins.workflow.steps.StepContext;
import org.jenkinsci.plugins.workflow.steps.StepDescriptor;
import org.jenkinsci.plugins.workflow.steps.StepExecution;
import org.kohsuke.stapler.DataBoundConstructor;
import org.kohsuke.stapler.DataBoundSetter;

import java.util.Set;

/**
 * Represents the getSignedArtifact step that is executable via pipeline-script
 * For a how-to use example see *EndToEnd tests
 */
public class GetSignedArtifactStep extends SignPathStepBase {
    private final static String FunctionName = "getSignedArtifact";
    private final static String DisplayName = "Download SignPath Signed Artifact";

    @Deprecated
    private String organizationId;
    @Getter
    private String signingRequestId;
    @Getter
    private String outputArtifactPath;

    @DataBoundConstructor
    public GetSignedArtifactStep() {
        super();
    }

    @Override
    public StepExecution start(StepContext context) throws SignPathStepInvalidArgumentException {
        GetSignedArtifactStepInput input =  new GetSignedArtifactStepInput(
                ensureValidUUID(getOrganizationIdWithGlobal(), "organizationId"),
                ensureValidUUID(getSigningRequestId(), "signingRequestId"),
                ensureNotNull(getApiTokenCredentialId(), "apiTokenCredentialId"),
                ensureNotNull(getOutputArtifactPath(), "outputArtifactPath"));

        return new GetSignedArtifactStepExecution(input, getAndValidateApiConfiguration(), context);
    }

    @Override
    public DescriptorImpl getDescriptor() {
        return (DescriptorImpl) super.getDescriptor();
    }

    @Extension
    public static class DescriptorImpl extends StepDescriptor {

        @Override
        public Set<? extends Class<?>> getRequiredContext() {
            return Set.of(FilePath.class, Run.class, Launcher.class, TaskListener.class, EnvVars.class);
        }

        @Override
        public String getFunctionName() {
            return FunctionName;
        }

        @NonNull
        @Override
        public String getDisplayName() {
            return DisplayName;
        }
    }

    @Deprecated
    public String getOrganizationId() {
        return organizationId;
    }

    public String getOrganizationIdWithGlobal() {
        return stepOrGlobal(organizationId, SignPathPluginGlobalConfiguration.get().getOrganizationId());
    }

    @Deprecated
    @DataBoundSetter
    public void setOrganizationId(String organizationId) {
        this.organizationId = organizationId;
    }

    @DataBoundSetter
    public void setSigningRequestId(String signingRequestId) {
        this.signingRequestId = signingRequestId;
    }

    @DataBoundSetter
    public void setOutputArtifactPath(String outputArtifactPath) {
        this.outputArtifactPath = outputArtifactPath;
    }
}
