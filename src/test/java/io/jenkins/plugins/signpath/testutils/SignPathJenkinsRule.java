package io.jenkins.plugins.signpath.testutils;

import hudson.model.Descriptor;
import org.jenkinsci.plugins.workflow.cps.CpsFlowDefinition;
import org.jenkinsci.plugins.workflow.job.WorkflowJob;
import org.jvnet.hudson.test.JenkinsRule;

import java.io.IOException;

public class SignPathJenkinsRule extends JenkinsRule {

    public SignPathJenkinsRule() {
    }

    public WorkflowJob createWorkflow(String name, String script) throws IOException {
        WorkflowJob job = jenkins.createProject(WorkflowJob.class, name);
        try {
            job.setDefinition(new CpsFlowDefinition(String.format("node {%s}", script), true));
        } catch (Descriptor.FormException e) {
            throw new IllegalArgumentException(e);
        }
        return job;
    }
}