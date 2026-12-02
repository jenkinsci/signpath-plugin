package io.jenkins.plugins.signpath.common;

import java.io.Closeable;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * A temporary file that is deleted when it is closed
 */
public class TemporaryFile implements Closeable {
    private static final String PREFIX = "SignPathJenkinsPluginTemp";

    private final Path directory;
    private final Path file;

    /// A temporary file with a random name
    public TemporaryFile() throws IOException {
        directory = null;
        file = Files.createTempFile(PREFIX, null);
    }

    /// A temporary file with the file name of the given path. It is created in its own temporary directory,
    /// so the file name can be kept; the directories of the path are not used.
    public TemporaryFile(String path) throws IOException {
        String fileName = getFileName(path);
        if (fileName.isEmpty() || fileName.equals(".") || fileName.equals("..")) {
            throw new IllegalArgumentException(String.format("The path '%s' does not end with a file name.", path));
        }

        directory = Files.createTempDirectory(PREFIX);
        file = Files.createFile(directory.resolve(fileName));
    }

    /// The last segment of a path, with / or \ as separator independent of the operating system,
    /// because the path may come from an agent with another operating system
    public static String getFileName(String path) {
        return path.substring(Math.max(path.lastIndexOf('/'), path.lastIndexOf('\\')) + 1);
    }

    public File getFile() {
        return file.toFile();
    }

    public String getAbsolutePath() {
        return file.toAbsolutePath().toString();
    }

    public void copyFrom(InputStream in) throws IOException {
        Files.copy(in, file, StandardCopyOption.REPLACE_EXISTING);
    }

    @Override
    public void close() {
        try {
            Files.deleteIfExists(file);
            if (directory != null) {
                Files.deleteIfExists(directory);
            }
        } catch (IOException ignored) {
            // a temporary file that cannot be deleted must not fail the build
        }
    }
}
