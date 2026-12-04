package io.groundtruth.dataset;

/**
 * A graded relevance judgment for one corpus document in one evaluation case.
 * Grades use the 4-point scale: 0 = not relevant, 1 = marginally relevant,
 * 2 = fairly relevant, 3 = highly relevant.
 */
public record Judgment(String docId, int grade, LabelProvenance provenance) {
}
