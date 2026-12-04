package io.groundtruth.compare;

import java.io.IOException;
import java.time.Instant;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import io.groundtruth.dataset.DatasetIo;
import io.groundtruth.runs.RunResult;

/**
 * Pins a baseline run for a dataset and manages explicit overrides of the
 * regression gate.
 *
 * <p>The pin file ({@code datasets/baseline/pinned-baseline.json}) records which
 * run id is the reference for a dataset plus when and why it was pinned. An
 * override file ({@code runs/overrides/override-<runId>.json}) documents that a
 * specific run was allowed to fail the gate, who approved it, and why. Overrides
 * are data, not secrets: they stay in the repository history.</p>
 */
public final class BaselineStore {

    private final Path pinFile;
    private final Path overridesDir;

    public BaselineStore(Path pinFile, Path overridesDir) throws IOException {
        this.pinFile = pinFile;
        this.overridesDir = overridesDir;
        Files.createDirectories(pinFile.getParent());
        Files.createDirectories(overridesDir);
    }

    public void pin(RunResult run, String pinnedBy, String reason) throws IOException {
        PinnedBaseline pin = new PinnedBaseline(run.metadata().datasetId(), run.metadata().runId(),
                Instant.now().toString(), pinnedBy, reason);
        DatasetIo.MAPPER.writerWithDefaultPrettyPrinter().writeValue(pinFile.toFile(), pin);
    }

    public Optional<PinnedBaseline> pinned() throws IOException {
        if (!Files.exists(pinFile)) {
            return Optional.empty();
        }
        return Optional.of(DatasetIo.MAPPER.readValue(pinFile.toFile(), PinnedBaseline.class));
    }

    public void addOverride(String runId, String baselineRunId, String reason, String approvedBy) throws IOException {
        OverrideRecord record = new OverrideRecord(runId, baselineRunId, reason, approvedBy,
                Instant.now().toString());
        Path file = overridesDir.resolve("override-" + runId + ".json");
        DatasetIo.MAPPER.writerWithDefaultPrettyPrinter().writeValue(file.toFile(), record);
    }

    public Optional<OverrideRecord> overrideFor(String runId) throws IOException {
        Path file = overridesDir.resolve("override-" + runId + ".json");
        if (!Files.exists(file)) {
            return Optional.empty();
        }
        return Optional.of(DatasetIo.MAPPER.readValue(file.toFile(), OverrideRecord.class));
    }

    public List<OverrideRecord> allOverrides() throws IOException {
        List<OverrideRecord> records = new ArrayList<>();
        try (var stream = Files.newDirectoryStream(overridesDir, "override-*.json")) {
            for (Path p : stream) {
                records.add(DatasetIo.MAPPER.readValue(p.toFile(), OverrideRecord.class));
            }
        }
        return records;
    }

    // ---- persisted shapes -------------------------------------------------

    public record PinnedBaseline(String datasetId, String runId, String pinnedAt, String pinnedBy, String reason) {
    }

    public record OverrideRecord(String runId, String baselineRunId, String reason, String approvedBy, String createdAt) {
    }
}
