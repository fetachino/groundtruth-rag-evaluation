package io.groundtruth.metrics;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import io.groundtruth.dataset.Corpus;
import io.groundtruth.dataset.EvalCase;
import io.groundtruth.dataset.LabelStatus;
import io.groundtruth.retrieval.RetrievalResult;

/**
 * Turns raw ranked output into per-case and aggregate metrics.
 */
public final class MetricsEngine {

    /** Standard cutoffs; can be overridden per run. */
    public static final int[] DEFAULT_CUTOFFS = {1, 3, 5, 10};

    /**
     * Evaluate one case's ranked output at every cutoff.
     *
     * @param ranked the full ranked doc ids from the adapter (may be empty)
     */
    public List<CaseEvaluation> evaluateCase(EvalCase c, Corpus corpus, List<RetrievalResult> ranked,
                                             int[] cutoffs) {
        List<String> docIds = ranked.stream().map(RetrievalResult::docId).toList();
        Set<String> relevant = new HashSet<>(c.relevantDocIds() == null ? List.of() : c.relevantDocIds());
        Map<String, Integer> graded = gradedRelevance(c);
        if (graded.isEmpty() && !relevant.isEmpty()) {
            for (String docId : relevant) {
                graded.put(docId, 1);
            }
        }

        List<MetricFunctions.RetrievedText> texts = new ArrayList<>();
        for (RetrievalResult r : ranked) {
            corpus.byId(r.docId()).ifPresent(d -> texts.add(new MetricFunctions.RetrievedText(d.id(), d.fullText())));
        }

        List<CaseEvaluation> evaluations = new ArrayList<>();
        for (int k : cutoffs) {
            long start = System.nanoTime();
            Map<String, Boolean> phrasesFound = MetricFunctions.evidencePhrasesFound(
                    texts,
                    c.expectedEvidence() == null ? List.of() : c.expectedEvidence());
            double phraseCoverage = phrasesFound.isEmpty() ? Double.NaN :
                    phrasesFound.values().stream().filter(Boolean::booleanValue).count() / (double) phrasesFound.size();
            double citationCoverage = MetricFunctions.citationCoverage(docIds, c.expectedCitations());
            evaluations.add(new CaseEvaluation(
                    c.id(), k, docIds,
                    MetricFunctions.recallAtK(docIds, relevant, k),
                    MetricFunctions.precisionAtK(docIds, relevant, k),
                    MetricFunctions.reciprocalRank(docIds, relevant),
                    MetricFunctions.ndcgAtK(docIds, relevant, graded, k),
                    phraseCoverage,
                    phrasesFound,
                    citationCoverage,
                    System.nanoTime() - start));
        }
        return evaluations;
    }

    private static Map<String, Integer> gradedRelevance(EvalCase c) {
        Map<String, Integer> graded = new LinkedHashMap<>();
        if (c.gradedJudgments() != null) {
            for (var j : c.gradedJudgments()) {
                if (j.grade() > 0) {
                    graded.put(j.docId(), j.grade());
                }
            }
        }
        return graded;
    }

    /** Alias used by tests and the metrics engine's public contract. */
    public record DocumentText(String docId, String text) {
    }
}
