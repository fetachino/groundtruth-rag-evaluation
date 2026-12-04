package io.groundtruth.runs;

import java.util.List;
import java.util.Map;

import io.groundtruth.metrics.CaseEvaluation;
import io.groundtruth.metrics.MetricSummary;

/**
 * The complete, self-contained record of an evaluation run: metadata, aggregate
 * metrics, and the raw per-case ranked output so every metric can be recomputed
 * and every failing case can be inspected.
 */
public record RunResult(
        RunMetadata metadata,
        List<MetricSummary> summaries,
        List<CaseRecord> cases
) {

    /** Raw output and metrics for one case in one run. */
    public record CaseRecord(
            String caseId,
            String query,
            String difficulty,
            List<io.groundtruth.retrieval.RetrievalResult> ranked,
            /** Metrics at the primary cutoff (the largest configured cutoff, typically 10). */
            Map<String, Object> metricsAtPrimaryCutoff,
            List<CaseEvaluation> evaluations
    ) {
    }

    public MetricSummary summaryAtCutoff(int k) {
        return summaries.stream().filter(s -> s.cutoff() == k).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("No summary for cutoff " + k));
    }
}
