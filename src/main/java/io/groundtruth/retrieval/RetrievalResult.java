package io.groundtruth.retrieval;

/**
 * One retrieved document with its raw score and 1-based rank.
 */
public record RetrievalResult(String docId, double score, int rank) {
}
