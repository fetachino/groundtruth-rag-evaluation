package io.groundtruth.compare;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import io.groundtruth.metrics.MetricSummary;
import io.groundtruth.retrieval.RetrievalResult;
import io.groundtruth.runs.RunMetadata;
import io.groundtruth.runs.RunResult;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Regression detection: deltas, thresholds, and malformed comparisons. */
class RunComparisonTest {

    private static RunResult run(String runId, double recall10) {
        MetricSummary summary = new MetricSummary(10, 90, 12, recall10, 0.2, 0.7, 0.7, 0.8, 0.9,
                0.5, 0.8, 0.9, Map.of());
        Map<String, Object> cfg = new LinkedHashMap<>();
        cfg.put("adapterName", "bm25-default");
        cfg.put("topK", 10);
        cfg.put("cutoffs", List.of(1, 3, 5, 10));
        RunMetadata metadata = new RunMetadata(runId, "2026-12-04T00:00:00Z", 100, "ds1",
                "hash-ds", "hash-corpus", cfg, Map.of(), 1.0, null, null);
        RunResult.CaseRecord good = new RunResult.CaseRecord("q1", "query", "EASY",
                List.of(new RetrievalResult("d1", 1.0, 1)), Map.of("recallAtK", 1.0), List.of());
        RunResult.CaseRecord bad = new RunResult.CaseRecord("q2", "query2", "HARD",
                List.of(), Map.of("recallAtK", 0.0), List.of());
        return new RunResult(metadata, List.of(summary), List.of(good, bad));
    }

    @Test
    void detectsRecallDropBeyondThreshold() {
        RunResult baseline = run("base", 0.90);
        RunResult candidate = run("cand", 0.88); // -2pp
        RunComparison cmp = RunComparison.compare(baseline, candidate, 0.01);
        RunComparison.MetricDelta recall = cmp.metricDeltas().stream()
                .filter(d -> d.metric().equals("recall")).findFirst().orElseThrow();
        assertEquals(-0.02, recall.delta(), 1e-9);
        assertTrue(recall.regression());
    }

    @Test
    void ignoresRecallDropWithinThreshold() {
        RunResult baseline = run("base", 0.90);
        RunResult candidate = run("cand", 0.895); // -0.5pp
        RunComparison cmp = RunComparison.compare(baseline, candidate, 0.01);
        assertFalse(cmp.metricDeltas().stream().anyMatch(RunComparison.MetricDelta::regression));
    }

    @Test
    void nonRecallDeclinesAreInformationalNotRegressions() {
        RunResult baseline = run("base", 0.90);
        RunResult candidate = run("cand", 0.70); // recall dropped a lot...
        RunComparison cmp = RunComparison.compare(baseline, candidate, 0.01);
        // ...but only recall entries are flagged regression; precision/mrr/ndcg declines are not.
        assertTrue(cmp.metricDeltas().stream()
                .filter(d -> d.regression()).allMatch(d -> d.metric().equals("recall")));
    }

    @Test
    void reportsDecliningCasesSortedWorstFirst() {
        RunResult baseline = run("base", 0.9);
        RunResult candidate = run("cand", 0.9);
        // Overwrite q1 metrics so its recall declines from 1.0 to 0.0.
        RunResult.CaseRecord declined = new RunResult.CaseRecord("q1", "query", "EASY",
                List.of(), Map.of("recallAtK", 0.0), List.of());
        RunResult degraded = new RunResult(candidate.metadata(), candidate.summaries(),
                List.of(declined, candidate.cases().get(1)));
        RunComparison cmp = RunComparison.compare(baseline, degraded, 0.01);
        assertEquals(1, cmp.caseDeltas().size());
        assertEquals("q1", cmp.caseDeltas().get(0).caseId());
        assertEquals(-1.0, cmp.caseDeltas().get(0).delta(), 1e-9);
    }

    @Test
    void refusesToCompareDifferentDatasets() {
        assertThrows(IllegalArgumentException.class,
                () -> RunComparison.compare(run("a", 0.9), runWithDataset("b", "other-ds"), 0.01));
    }

    private static RunResult runWithDataset(String runId, String datasetId) {
        RunResult r = run(runId, 0.9);
        return new RunResult(new RunMetadata(r.metadata().runId(), r.metadata().createdAt(),
                r.metadata().durationMs(), datasetId, r.metadata().datasetSha256(),
                r.metadata().corpusSha256(), r.metadata().configuration(), r.metadata().environment(),
                r.metadata().runToRunConsistency(), null, null), r.summaries(), r.cases());
    }
}
