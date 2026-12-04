package io.groundtruth.cli;

import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Workspace root resolution. The container case matters most: the Docker image
 * sets {@code GROUNDTRUTH_ROOT=/data} and mounts the repository there, so the
 * CLI and the server must resolve the same workspace.
 */
class WorkspaceRootTest {

    @Test
    void explicitRootWins(@TempDir Path dir) {
        assertEquals(dir.toAbsolutePath().normalize(), WorkspaceRoot.resolve(dir));
    }

    @Test
    void systemPropertyIsUsedWhenNoExplicitRoot(@TempDir Path dir) {
        String previous = System.getProperty(WorkspaceRoot.PROPERTY);
        try {
            System.setProperty(WorkspaceRoot.PROPERTY, dir.toString());
            assertEquals(dir.toAbsolutePath().normalize(), WorkspaceRoot.resolve(null));
        } finally {
            if (previous == null) {
                System.clearProperty(WorkspaceRoot.PROPERTY);
            } else {
                System.setProperty(WorkspaceRoot.PROPERTY, previous);
            }
        }
    }

    @Test
    void fallsBackToWorkingDirectoryWhenNothingIsConfigured() {
        Path resolved = WorkspaceRoot.resolve(null);
        assertTrue(resolved.isAbsolute(), "resolved root must be absolute");
        assertEquals(Path.of("").toAbsolutePath().normalize(), resolved);
    }
}
