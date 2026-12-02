package io.jenkins.plugins.signpath.Common;

/// A simple logger interface, implemented by SignPathClientLogger
public interface SignPathClientSimpleLogger {
    void log(String message, Throwable ex);
    void log(String message);
}
