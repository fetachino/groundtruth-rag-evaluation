package io.groundtruth.cli;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import io.groundtruth.compare.BaselineStore;
import io.groundtruth.runs.RunStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import picocli.CommandLine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * End-to-end CLI tests against a small workspace built in a temp directory:
 * validate -> run -> pin-baseline -> gate pass -> gate fail -> override.
 */
class CliWorkflowTest {

    @TempDir
    Path root;

    private int execute(String... args) {
        return new CommandLine(new GroundtruthCli.RootCommand()).execute(args);
    }

    private void seedWorkspace() throws IOException {
        Files.createDirectories(root.resolve("datasets/corpus"));
        Files.writeString(root.resolve("datasets/corpus/docs.jsonl"),
                "{\"id\":\"d1\",\"title\":\"Cache stampede\",\"text\":\"A cache stampede happens when many workers fetch the same data. Request coalescing prevents it.\"}\n"
                        + "{\"id\":\"d2\",\"title\":\"Cache TTL\",\"text\":\"Choose TTL values that trade freshness against load.\"}\n"
                        + "{\"id\":\"d3\",\"title\":\"HTTP cache headers\",\"text\":\"Cache-Control sets max-age and no-store directives.\"}\n");
        Files.writeString(root.resolve("datasets/starter-dataset.json"), """
                {
                  "formatVersion": "1.0",
                  "datasetId": "cli-test-ds",
                  "name": "CLI test dataset",
                  "description": "small",
                  "corpusRef": "datasets/corpus/docs.jsonl",
                  "review": {"reviewedBy": "test", "reviewedAt": "2026-12-04", "reviewNotes": "", "reviewedCaseCount": 2, "unreviewedCaseCount": 1},
                  "cases": [
                    {"id": "q1", "query": "cache stampede", "difficulty": "EASY", "relevantDocIds": ["d1"],
                     "expectedEvidence": ["coalescing"], "expectedCitations": ["d1"], "labelStatus": "REVIEWED", "notes": ""},
                    {"id": "q2", "query": "cache ttl", "difficulty": "EASY", "relevantDocIds": ["d2"],
                     "expectedEvidence": ["TTL"], "expectedCitations": ["d2"], "labelStatus": "REVIEWED", "notes": ""},
                    {"id": "q3", "query": "quantum blockchain", "difficulty": "UNANSWERABLE", "relevantDocIds": [],
                     "expectedEvidence": [], "expectedCitations": [], "labelStatus": "GENERATED_UNREVIEWED", "notes": "candidate"}
                  ]
                }
                """);
    }

    @Test
    void validateFailsOnMalformedDataset() throws IOException {
        seedWorkspace();
        Files.writeString(root.resolve("datasets/starter-dataset.json"),
                "{\"formatVersion\":\"0.9\",\"datasetId\":\"x\",\"name\":\"x\",\"corpusRef\":\"c\",\"cases\":[]}");
        assertEquals(1, execute("validate", "--root", root.toString(), "--quiet"));
    }

    @Test
    void validatePassesOnSeededWorkspace() throws IOException {
        seedWorkspace();
        assertEquals(0, execute("validate", "--root", root.toString(), "--quiet"));
    }

    @Test
    void fullWorkflowRunPinGateAndRegression() throws IOException {
        seedWorkspace();
        assertEquals(0, execute("validate", "--root", root.toString(), "--quiet"));
        // baseline run
        assertEquals(0, execute("run", "--root", root.toString(), "-c", "bm25-default", "--quiet"));
        RunStore store = new RunStore(root.resolve("runs"));
        List<io.groundtruth.runs.RunStore.StoredRun> runs = store.list();
        assertEquals(1, runs.size());
        String baselineId = runs.get(0).result().metadata().runId();

        // pin it
        assertEquals(0, execute("pin-baseline", "--root", root.toString(), baselineId,
                "--reason", "test baseline", "--quiet"));
        BaselineStore baselines = new BaselineStore(root.resolve("datasets/baseline/pinned-baseline.json"),
                root.resolve("runs/overrides"));
        assertTrue(baselines.pinned().isPresent());

        // gate on a fresh identical run must pass
        assertEquals(0, execute("gate", "--root", root.toString(), "--quiet"));

        // a degraded run must trip the gate (exit 1) and accept an override
        assertEquals(0, execute("run", "--root", root.toString(), "-c", "bm25-default",
                "--param", "minScore=8", "--quiet"));
        List<io.groundtruth.runs.RunStore.StoredRun> after = store.list();
        String degradedId = after.get(0).result().metadata().runId();
        assertEquals(1, execute("gate", "--root", root.toString(), degradedId, "--quiet"));
        assertEquals(0, execute("gate", "--root", root.toString(), degradedId,
                "--override-reason", "deliberately degraded run to test the gate",
                "--approved-by", "test", "--quiet"));
        assertTrue(baselines.overrideFor(degradedId).isPresent());
    }

    @Test
    void rerunConfirmsReproducibility() throws IOException {
        seedWorkspace();
        assertEquals(0, execute("run", "--root", root.toString(), "-c", "bm25-default", "--quiet"));
        String runId = new RunStore(root.resolve("runs")).list().get(0).result().metadata().runId();
        assertEquals(0, execute("rerun", "--root", root.toString(), runId, "--quiet"));
    }

    @Test
    void unknownConfigIsAUsageError() throws IOException {
        seedWorkspace();
        assertEquals(2, execute("run", "--root", root.toString(), "-c", "no-such-adapter", "--quiet"));
    }
}
