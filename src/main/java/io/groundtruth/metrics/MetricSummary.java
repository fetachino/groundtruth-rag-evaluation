package io.groundtruth.metrics;

import java.util.Map;

/**
 * Aggregate metrics for one cutoff k across all evaluable cases of a run.
 *
 * <p>Cases with no relevant documents (UNANSWERABLE) are excluded from
 * Recall/Precision/MRR/NDCG means and reported separately through
 * {@link #unanswerableRejectionRate}. Evidence coverage is the mean over cases
 * that declare expectedEvidence phrases.</p>
 */
public record MetricSummary(
        int cutoff,
        int evaluatedCases,
        int unanswerableCases,
        Double recallAtK,
        Double precisionAtK,
        Double mrr,
        Double ndcgAtK,
        Double evidenceCoverage,
        Double citationCoverage,
        Double unanswerableRejectionRate,
        /** Mean Recall@k restricted to REVIEWED cases. */
        Double recallReviewedOnly,
        /** Mean Recall@k restricted to GENERATED_UNREVIEWED cases. */
        Double recallUnreviewedOnly,
        Map<String, DifficultySummary> byDifficulty
) {

    /** Per-difficulty aggregate (means of the same core metrics). */
    public record DifficultySummary(
            int cases,
            Double recallAtK,
            Double precisionAtK,
            Double mrr,
            Double ndcgAtK
    ) {
    }
}
