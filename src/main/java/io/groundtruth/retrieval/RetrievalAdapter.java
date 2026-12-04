package io.groundtruth.retrieval;

import java.util.List;

import io.groundtruth.dataset.Corpus;

/**
 * The boundary between Groundtruth and any retrieval system under test.
 *
 * <p>Adapters must be deterministic when the underlying retrieval system is
 * deterministic: the same corpus, query, and configuration must always produce
 * the same ranked list. Groundtruth verifies this at run time by executing every
 * case twice and comparing the ranked outputs (run-to-run consistency).</p>
 */
public interface RetrievalAdapter {

    /** Human-readable configuration name, e.g. "bm25-default". */
    String name();

    /**
     * Rank the corpus for the query. Implementations must return at most
     * {@code topK} results ordered best-first, ranks 1..n, no duplicate doc ids.
     * Returning an empty list is valid (the tuned configuration abstains when
     * nothing clears its minimum score).
     */
    List<RetrievalResult> retrieve(Corpus corpus, String query, int topK);
}
