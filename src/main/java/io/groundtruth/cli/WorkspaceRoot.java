package io.groundtruth.cli;

import java.nio.file.Path;

/**
 * Resolves the workspace root (the directory holding {@code datasets/} and
 * {@code runs/}) from the most explicit source available.
 *
 * <p>Resolution order:
 * <ol>
 *   <li>an explicit path (CLI {@code --root}, or the value passed by the
 *       Spring context)</li>
 *   <li>the system property {@code groundtruth.root}</li>
 *   <li>the environment variable {@code GROUNDTRUTH_ROOT}</li>
 *   <li>the current working directory</li>
 * </ol>
 *
 * <p>The environment variable matters for containers: the Docker image sets
 * {@code GROUNDTRUTH_ROOT=/data} where the repository is mounted, and the CLI
 * and the server must agree on that location.</p>
 */
public final class WorkspaceRoot {

    public static final String PROPERTY = "groundtruth.root";
    public static final String ENV_VAR = "GROUNDTRUTH_ROOT";

    private WorkspaceRoot() {
    }

    public static Path resolve(Path explicitRoot) {
        if (explicitRoot != null) {
            return explicitRoot.toAbsolutePath().normalize();
        }
        String property = System.getProperty(PROPERTY);
        if (property != null && !property.isBlank()) {
            return Path.of(property).toAbsolutePath().normalize();
        }
        String env = System.getenv(ENV_VAR);
        if (env != null && !env.isBlank()) {
            return Path.of(env).toAbsolutePath().normalize();
        }
        return Path.of("").toAbsolutePath().normalize();
    }
}
