package io.groundtruth.runs;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

import io.groundtruth.dataset.Corpus;
import io.groundtruth.dataset.DatasetIo;
import io.groundtruth.dataset.EvalDataset;
import io.groundtruth.metrics.MetricSummary;
import io.groundtruth.metrics.MetricsEngine;
import io.groundtruth.retrieval.RetrievalAdapters;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Integration over the real repository dataset: loads the actual files from
 * datasets/ and evaluates the baseline configuration end to end. Skips cleanly
 * with a disclosure message when the dataset files are not present (e.g. a
 * source-only checkout), so the omission is never silently swallowed.
 */
class EvaluationRunnerIntegrationTest {

    private static final Path ROOT = Path.of("").toAbsolutePath();
    private static final Path DATASET = ROOT.resolve("datasets/starter-dataset.json");
    private static final Path CORPUS = ROOT.resolve("datasets/corpus/docs.jsonl");

    private static boolean datasetAvailable() {
        return java.nio.file.Files.exists(DATASET) && java.nio.file.Files.exists(CORPUS);
    }

    private RunResult baselineRun() throws IOException {
        EvalDataset dataset = DatasetIo.loadDataset(DATASET);
        Corpus corpus = DatasetIo.loadCorpus(CORPUS);
        return new EvaluationRunner().run(dataset, corpus, DATASET, CORPUS,
                RetrievalAdapters.baselineAdapter(), 10, MetricsEngine.DEFAULT_CUTOFFS, "test");
    }

    @Test
    void evaluatesRealDatasetWithConsistentOutput() throws IOException {
        org.junit.jupiter.api.Assumptions.assumeTrue(datasetAvailable(),
                () -> "dataset files not present at " + DATASET + "; skipping repository integration test");
        RunResult run = baselineRun();
        assertEquals("starter-retrieval-v1", run.metadata().datasetId());
        assertEquals(101, run.cases().size());
        assertEquals(1.0, run.metadata().runToRunConsistency(), 1e-9,
                "deterministic adapter must produce identical rankings on every case");
    }

    @Test
    void metricsAreWithinValidRanges() throws IOException {
        org.junit.jupiter.api.Assumptions.assumeTrue(datasetAvailable(), "dataset not present");
        RunResult run = baselineRun();
        for (MetricSummary s : run.summaries()) {
            assertInRange("recall@" + s.cutoff(), s.recallAtK(), 0, 1);
            assertInRange("precision@" + s.cutoff(), s.precisionAtK(), 0, 1);
            assertInRange("mrr@" + s.cutoff(), s.mrr(), 0, 1);
            assertInRange("ndcg@" + s.cutoff(), s.ndcgAtK(), 0, 1);
            assertNotNull(s.unanswerableRejectionRate(), "unanswerable cases exist so rejection rate must be reported");
        }
        // Recall@10 cannot be worse than Recall@3 aggregated over the same cases.
        MetricSummary r3 = run.summaryAtCutoff(3);
        MetricSummary r10 = run.summaryAtCutoff(10);
        assertTrue(r10.recallAtK() >= r3.recallAtK() - 1e-9);
    }

    @Test
    void rerunsProduceIdenticalRankings() throws IOException {
        org.junit.jupiter.api.Assumptions.assumeTrue(datasetAvailable(), "dataset not present");
        RunResult a = baselineRun();
        RunResult b = baselineRun();
        assertEquals(a.cases().size(), b.cases().size());
        for (int i = 0; i < a.cases().size(); i++) {
            List<String> idsA = a.cases().get(i).ranked().stream().map(r -> r.docId()).toList();
            List<String> idsB = b.cases().get(i).ranked().stream().map(r -> r.docId()).toList();
            assertEquals(idsA, idsB, "ranking must be reproducible for case " + a.cases().get(i).caseId());
            // scores are not asserted equal: timing metadata may differ, scores must not
            assertEquals(a.cases().get(i).ranked().get(0).score(),
                    b.cases().get(i).ranked().get(0).score(), 1e-12);
        }
    }

    @Test
    void unanswerableCasesHaveEmptyRelevantSetAndSeparateReporting() throws IOException {
        org.junit.jupiter.api.Assumptions.assumeTrue(datasetAvailable(), "dataset not present");
        RunResult run = baselineRun();
        long unanswerable = run.cases().stream()
                .filter(c -> "UNANSWERABLE".equals(c.difficulty())).count();
        assertTrue(unanswerable >= 8, "starter dataset must include unanswerable cases, found " + unanswerable);
        MetricSummary s = run.summaryAtCutoff(10);
        assertEquals(unanswerable, s.unanswerableCases());
        assertEquals(run.cases().size() - unanswerable, s.evaluatedCases());
    }

    private static void assertInRange(String label, Double v, double lo, double hi) {
        assertNotNull(v, label + " must be reported");
        assertTrue(v >= lo && v <= hi, label + " out of range: " + v);
    }
}
