package io.groundtruth.metrics;

import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Metric definitions verified against small fixtures whose values were computed
 * by hand, documented in docs/metrics.md.
 */
class MetricFunctionsTest {

    // ---- Recall@k -----------------------------------------------------------

    @Test
    void recallAtKCountsRelevantWithinK() {
        var ranked = List.of("a", "b", "c", "d");
        var relevant = Set.of("b", "d", "x");
        // top-4 contains b and d -> 2 of 3 relevant
        assertEquals(2.0 / 3, MetricFunctions.recallAtK(ranked, relevant, 4), 1e-9);
        // top-1 contains only a
        assertEquals(0.0, MetricFunctions.recallAtK(ranked, relevant, 1), 1e-9);
        // top-2 contains only b
        assertEquals(1.0 / 3, MetricFunctions.recallAtK(ranked, relevant, 2), 1e-9);
    }

    @Test
    void recallAtKIsUndefinedWithoutRelevantDocs() {
        assertTrue(Double.isNaN(MetricFunctions.recallAtK(List.of("a"), Set.of(), 3)));
    }

    // ---- Precision@k --------------------------------------------------------

    @Test
    void precisionAtKDividesByKNotByResults() {
        // 1 hit in top-2 -> 0.5 even though only 2 results exist and k=2.
        assertEquals(0.5, MetricFunctions.precisionAtK(List.of("a", "b"), Set.of("b"), 2), 1e-9);
        // 1 hit in top-3 of a 2-item list -> 1/3: precision divides by k, not list length.
        assertEquals(1.0 / 3, MetricFunctions.precisionAtK(List.of("a", "b"), Set.of("b"), 3), 1e-9);
    }

    @Test
    void precisionAtKFullList() {
        // two occurrences of "r" in the top-4 -> 2/4
        assertEquals(0.5, MetricFunctions.precisionAtK(List.of("r", "x", "r", "x"), Set.of("r"), 4), 1e-9);
    }

    // ---- MRR ----------------------------------------------------------------

    @Test
    void reciprocalRankUsesFirstRelevantHit() {
        var ranked = List.of("x", "x", "r", "r");
        assertEquals(1.0 / 3, MetricFunctions.reciprocalRank(ranked, Set.of("r")), 1e-9);
        assertEquals(1.0, MetricFunctions.reciprocalRank(List.of("r"), Set.of("r")), 1e-9);
        assertEquals(0.0, MetricFunctions.reciprocalRank(List.of("x", "y"), Set.of("r")), 1e-9);
    }

    @Test
    void reciprocalRankUndefinedWithoutRelevantDocs() {
        assertTrue(Double.isNaN(MetricFunctions.reciprocalRank(List.of("a"), Set.of())));
    }

    // ---- NDCG@k -------------------------------------------------------------

    @Test
    void ndcgBinaryPerfectRankingIsOne() {
        var ranked = List.of("r1", "r2", "x");
        var relevant = Set.of("r1", "r2");
        assertEquals(1.0, MetricFunctions.ndcgAtK(ranked, relevant, Map.of(), 3), 1e-9);
    }

    @Test
    void ndcgBinaryKnownValue() {
        // Relevant doc at rank 2 of 2: DCG = 1/log2(3) = 0.63093, IDCG = 1/log2(2) = 1.
        var ranked = List.of("x", "r");
        assertEquals(1.0 / (Math.log(3) / Math.log(2)),
                MetricFunctions.ndcgAtK(ranked, Set.of("r"), Map.of(), 2), 1e-9);
    }

    @Test
    void ndcgGradedPenalizesWrongOrder() {
        // Judgments: a=3, b=1. Best order is a before b.
        var graded = Map.of("a", 3, "b", 1);
        var relevant = Set.of("a", "b");
        double perfect = MetricFunctions.ndcgAtK(List.of("a", "b"), relevant, graded, 2);
        double swapped = MetricFunctions.ndcgAtK(List.of("b", "a"), relevant, graded, 2);
        assertEquals(1.0, perfect, 1e-9);
        // Swapped: DCG = 1/log2(2) + 7/log2(3); IDCG = 7/log2(2) + 1/log2(3)
        double expected = (1.0 + 7.0 / (Math.log(3) / Math.log(2))) /
                (7.0 + 1.0 / (Math.log(3) / Math.log(2)));
        assertEquals(expected, swapped, 1e-9);
        assertTrue(swapped < perfect);
    }

    @Test
    void ndcgIgnoresDocumentsBeyondK() {
        var graded = Map.of("a", 3, "b", 1);
        // Relevant doc beyond k=1 contributes nothing.
        assertEquals(1.0, MetricFunctions.ndcgAtK(List.of("a", "b"), Set.of("a", "b"), graded, 1), 1e-9);
    }

    @Test
    void ndcgUndefinedWithoutRelevantDocs() {
        assertTrue(Double.isNaN(MetricFunctions.ndcgAtK(List.of("x"), Set.of(), Map.of(), 3)));
    }

    // ---- Evidence coverage ----------------------------------------------------

    @Test
    void evidencePhrasesFoundMatchesCaseInsensitivelyAcrossRetrievedText() {
        var docs = List.of(
                new MetricFunctions.RetrievedText("d1", "Cache-Control sets max-age"),
                new MetricFunctions.RetrievedText("d2", "something else"));
        var found = MetricFunctions.evidencePhrasesFound(docs, List.of("MAX-AGE", "ttl"));
        assertEquals(Boolean.TRUE, found.get("MAX-AGE"));
        assertEquals(Boolean.FALSE, found.get("ttl"));
    }

    // ---- Citation coverage ----------------------------------------------------

    @Test
    void citationCoverageCountsExpectedCitationsInRanking() {
        assertEquals(0.5, MetricFunctions.citationCoverage(List.of("a", "b"), List.of("a", "z")), 1e-9);
        assertEquals(1.0, MetricFunctions.citationCoverage(List.of("a", "b"), List.of("a", "b")), 1e-9);
    }

    @Test
    void citationCoverageUndefinedWhenNothingExpected() {
        assertTrue(Double.isNaN(MetricFunctions.citationCoverage(List.of("a"), List.of())));
    }
}
