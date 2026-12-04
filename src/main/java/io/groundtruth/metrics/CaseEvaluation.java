package io.groundtruth.metrics;

import java.util.List;
import java.util.Map;

/**
 * Metric results for a single evaluation case at a single cutoff k, plus
 * evidence-coverage detail. Raw ranked output is kept separately in the run
 * record so every number here can be recomputed from stored raw results.
 */
public record CaseEvaluation(
        String caseId,
        int k,
        List<String> rankedDocIds,
        double recallAtK,
        double precisionAtK,
        double reciprocalRank,
        double ndcgAtK,
        /** Fraction of expectedEvidence phrases present in the retrieved documents. */
        double evidenceCoverage,
        /** Which expected phrases were found, aligned with the case's expectedEvidence list. */
        Map<String, Boolean> evidencePhrasesFound,
        /** Fraction of expectedCitations present in the ranked output (0 if none expected). */
        double citationCoverage,
        long evaluationNanos
) {
}
