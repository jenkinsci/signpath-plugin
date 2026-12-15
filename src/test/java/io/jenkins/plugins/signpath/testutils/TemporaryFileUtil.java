package io.jenkins.plugins.signpath.testutils;

import hudson.Util;
import io.jenkins.plugins.signpath.common.TemporaryFile;

import java.io.ByteArrayInputStream;
import java.io.IOException;

public class TemporaryFileUtil {
    public static TemporaryFile create(byte[] content) throws IOException {
        TemporaryFile temporaryFile = new TemporaryFile();
        temporaryFile.copyFrom(new ByteArrayInputStream(content));
        return temporaryFile;
    }

    /// The MD5 digest that Jenkins uses for fingerprints
    public static String getDigestAndDispose(TemporaryFile temporaryFile) throws IOException {
        try (TemporaryFile ignored = temporaryFile) {
            return Util.getDigestOf(temporaryFile.getFile());
        }
    }
}
