package io.groundtruth.retrieval;

import java.util.List;

/**
 * Okapi BM25 scoring over a precomputed document-term index.
 * Deterministic: scores are pure functions of token counts and query tokens.
 */
final class Bm25 {

    private final double k1;
    private final double b;

    Bm25(double k1, double b) {
        this.k1 = k1;
        this.b = b;
    }

    /**
     * Score one document against the query tokens.
     *
     * @param docTokens  tokens of the document
     * @param queryTokens tokens of the query
     * @param docFreqs   document frequency (number of docs containing term) per term
     * @param totalDocs  total number of documents in the corpus
     * @param avgDocLength average document length in tokens
     */
    double score(List<String> docTokens, List<String> queryTokens,
                 java.util.Map<String, Integer> docFreqs, int totalDocs, double avgDocLength) {
        if (queryTokens.isEmpty() || docTokens.isEmpty()) {
            return 0.0;
        }
        java.util.Map<String, Integer> tf = new java.util.HashMap<>();
        for (String t : docTokens) {
            tf.merge(t, 1, Integer::sum);
        }
        double dl = docTokens.size();
        double score = 0.0;
        for (String term : queryTokens) {
            int f = tf.getOrDefault(term, 0);
            if (f == 0) {
                continue;
            }
            int n = docFreqs.getOrDefault(term, 0);
            double idf = Math.log(1.0 + (totalDocs - n + 0.5) / (n + 0.5));
            double tfNorm = (f * (k1 + 1.0)) / (f + k1 * (1.0 - b + b * (dl / avgDocLength)));
            score += idf * tfNorm;
        }
        return score;
    }
}
