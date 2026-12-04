package io.groundtruth.runs;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

import io.groundtruth.dataset.DatasetIo;

/**
 * File-based persistence for evaluation runs. Each run is one JSON file named
 * {@code <timestamp>-<runId>.json} under the runs directory, containing metadata,
 * aggregate metrics, and raw per-case ranked output. Runs are intended to be
 * committed to the repository so comparisons and regressions are auditable.
 */
public final class RunStore {

    private final Path runsDir;

    public RunStore(Path runsDir) throws IOException {
        this.runsDir = runsDir;
        Files.createDirectories(runsDir);
    }

    public Path save(RunResult result) throws IOException {
        String fileName = timestamped(result.metadata().createdAt()) + "-" + result.metadata().runId() + ".json";
        Path file = runsDir.resolve(fileName);
        DatasetIo.MAPPER.writerWithDefaultPrettyPrinter().writeValue(file.toFile(), result);
        return file;
    }

    public List<StoredRun> list() throws IOException {
        List<StoredRun> runs = new ArrayList<>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(runsDir, "*.json")) {
            for (Path p : stream) {
                try {
                    RunResult result = DatasetIo.MAPPER.readValue(p.toFile(), RunResult.class);
                    runs.add(new StoredRun(p, result));
                } catch (IOException e) {
                    // Skip unreadable files; the caller can inspect the directory.
                }
            }
        }
        runs.sort(Comparator.comparing((StoredRun r) -> r.result.metadata().createdAt()).reversed());
        return runs;
    }

    public Optional<RunResult> byId(String runId) throws IOException {
        return list().stream()
                .filter(r -> r.result().metadata().runId().equals(runId))
                .map(StoredRun::result)
                .findFirst();
    }

    public record StoredRun(Path file, RunResult result) {
    }

    private static String timestamped(String iso) {
        return iso.replace(":", "").replace("-", "").replace(".", "").replace("Z", "").substring(0, 15);
    }
}
