package io.groundtruth.metrics;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Pure metric functions. Every definition here is mirrored in docs/metrics.md
 * and verified against hand-checkable fixtures in the test suite.
 *
 * <p>Conventions:</p>
 * <ul>
 *   <li>Relevance for Recall/Precision/MRR is binary: a document is relevant iff
 *       it is in {@code relevantDocIds} or has grade &gt; 0 in gradedJudgments.</li>
 *   <li>NDCG uses graded gains when gradedJudgments exist (gain = 2^grade - 1),
 *       otherwise binary gains (gain = 1).</li>
 *   <li>Ranking starts at rank 1. Discount is log2(rank + 1).</li>
 *   <li>Cases with no relevant documents are excluded from Recall/Precision/MRR
 *       aggregates (they are reported separately as the unanswerable rejection rate).</li>
 * </ul>
 */
public final class MetricFunctions {

    private MetricFunctions() {
    }

    /** Recall@k = |relevant ∩ top-k| / |relevant|. Undefined (NaN) when no relevant docs. */
    public static double recallAtK(List<String> ranked, Set<String> relevant, int k) {
        if (relevant.isEmpty()) {
            return Double.NaN;
        }
        long hits = topK(ranked, k).stream().filter(relevant::contains).count();
        return (double) hits / relevant.size();
    }

    /** Precision@k = |relevant ∩ top-k| / k. Undefined (NaN) when no relevant docs. */
    public static double precisionAtK(List<String> ranked, Set<String> relevant, int k) {
        if (relevant.isEmpty()) {
            return Double.NaN;
        }
        List<String> top = topK(ranked, k);
        long hits = top.stream().filter(relevant::contains).count();
        return (double) hits / k;
    }

    /**
     * Reciprocal rank of the first relevant document; 0 when none is retrieved
     * within the whole ranked list.
     */
    public static double reciprocalRank(List<String> ranked, Set<String> relevant) {
        if (relevant.isEmpty()) {
            return Double.NaN;
        }
        for (int i = 0; i < ranked.size(); i++) {
            if (relevant.contains(ranked.get(i))) {
                return 1.0 / (i + 1);
            }
        }
        return 0.0;
    }

    /**
     * NDCG@k. Gains: 2^grade - 1 for graded judgments (grade of a doc not judged = 0),
     * binary gain 1 when no graded judgments exist. Ideal DCG sorts available gains
     * in descending order.
     */
    public static double ndcgAtK(List<String> ranked, Set<String> relevant,
                                 Map<String, Integer> gradedRelevance, int k) {
        if (relevant.isEmpty()) {
            return Double.NaN;
        }
        boolean graded = gradedRelevance != null && !gradedRelevance.isEmpty();
        double dcg = 0.0;
        List<String> top = topK(ranked, k);
        for (int i = 0; i < top.size(); i++) {
            String docId = top.get(i);
            double gain;
            if (graded) {
                int grade = gradedRelevance.getOrDefault(docId, 0);
                gain = Math.pow(2, grade) - 1;
            } else {
                gain = relevant.contains(docId) ? 1.0 : 0.0;
            }
            dcg += gain / log2(i + 2);
        }
        // Ideal: all judged gains (graded) or the relevant set (binary), best first.
        List<Double> idealGains = new java.util.ArrayList<>();
        if (graded) {
            for (Map.Entry<String, Integer> e : gradedRelevance.entrySet()) {
                if (e.getValue() > 0) {
                    idealGains.add(Math.pow(2, e.getValue()) - 1);
                }
            }
        } else {
            for (int i = 0; i < relevant.size(); i++) {
                idealGains.add(1.0);
            }
        }
        idealGains.sort(java.util.Collections.reverseOrder());
        double idcg = 0.0;
        for (int i = 0; i < Math.min(k, idealGains.size()); i++) {
            idcg += idealGains.get(i) / log2(i + 2);
        }
        if (idcg == 0.0) {
            return 0.0;
        }
        return dcg / idcg;
    }

    /**
     * Evidence coverage for one case: the fraction of expected phrases that appear
     * (case-insensitively, whitespace-normalized) in the text of any retrieved document.
     */
    public static Map<String, Boolean> evidencePhrasesFound(List<RetrievedText> retrieved, List<String> phrases) {
        Map<String, Boolean> found = new LinkedHashMap<>();
        if (phrases == null) {
            return found;
        }
        for (String phrase : phrases) {
            String needle = normalize(phrase);
            boolean hit = false;
            for (RetrievedText doc : retrieved) {
                if (normalize(doc.text()).contains(needle)) {
                    hit = true;
                    break;
                }
            }
            found.put(phrase, hit);
        }
        return found;
    }

    /** Citation coverage: fraction of expectedCitations present in the ranked doc ids. */
    public static double citationCoverage(List<String> ranked, List<String> expectedCitations) {
        if (expectedCitations == null || expectedCitations.isEmpty()) {
            return Double.NaN;
        }
        long found = expectedCitations.stream().filter(ranked::contains).count();
        return (double) found / expectedCitations.size();
    }

    public static List<String> topK(List<String> ranked, int k) {
        return ranked.size() <= k ? ranked : ranked.subList(0, k);
    }

    private static double log2(double x) {
        return Math.log(x) / Math.log(2);
    }

    private static String normalize(String s) {
        return s.toLowerCase(java.util.Locale.ROOT).replaceAll("\\s+", " ").trim();
    }

    /** The text of one retrieved document, used for evidence-phrase matching. */
    public record RetrievedText(String docId, String text) {
    }
}
