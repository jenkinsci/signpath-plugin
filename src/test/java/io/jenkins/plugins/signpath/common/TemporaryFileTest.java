package io.jenkins.plugins.signpath.common;

import org.junit.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.Assert.*;

public class TemporaryFileTest {

    @Test
    public void create_withName() throws IOException {
        // ACT
        try (TemporaryFile temporaryFile = new TemporaryFile("file.txt")) {

            // ASSERT
            assertTrue(temporaryFile.getAbsolutePath().endsWith("file.txt"));
            assertTrue(temporaryFile.getFile().isFile());
        }
    }

    @Test
    public void create_withSubfolder_usesOnlyTheFileName() throws IOException {
        for (String path : new String[]{"subfolder/file.txt", "subfolder\\file.txt", "../file.txt"}) {
            // ACT
            try (TemporaryFile temporaryFile = new TemporaryFile(path)) {

                // ASSERT
                assertEquals(path, "file.txt", temporaryFile.getFile().getName());
                assertFalse(path, temporaryFile.getAbsolutePath().contains("subfolder"));
            }
        }
    }

    @Test
    public void create_withoutFileName_throws() {
        for (String path : new String[]{"", "subfolder/", "..", "subfolder/.."}) {
            // ACT
            Throwable ex = assertThrows(path, IllegalArgumentException.class, () -> new TemporaryFile(path));

            // ASSERT
            assertEquals(String.format("The path '%s' does not end with a file name.", path), ex.getMessage());
        }
    }

    @Test
    public void close_deletesTheFileAndItsDirectory() throws IOException {
        TemporaryFile temporaryFile = new TemporaryFile("file.txt");
        Path file = temporaryFile.getFile().toPath();

        // ACT
        temporaryFile.close();

        // ASSERT
        assertFalse(Files.exists(file));
        assertFalse(Files.exists(file.getParent()));
    }
}
