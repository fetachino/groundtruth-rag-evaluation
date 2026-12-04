package io.groundtruth.retrieval;

import java.util.List;

/**
 * Named retrieval configurations evaluated in the starter experiments.
 */
public final class RetrievalAdapters {

    /** The pinned baseline configuration. Plain BM25. */
    public static final String BASELINE_NAME = "bm25-default";

    private RetrievalAdapters() {
    }

    public static RetrievalConfig baselineConfig() {
        return new RetrievalConfig("bm25-default", 1.2, 0.75, false, false, 0.0, 0.0, 0.0);
    }

    public static RetrievalConfig tunedConfig() {
        return new RetrievalConfig("bm25-tuned", 0.9, 0.4, true, true, 0.0, 0.0, 1.8);
    }

    public static RetrievalConfig hybridConfig() {
        return new RetrievalConfig("hybrid-phrase", 1.2, 0.75, true, true, 1.5, 2.0, 0.0);
    }

    /** All three configurations used in the starter experiments. */
    public static java.util.List<RetrievalAdapter> all() {
        return List.of(
                new LexicalAdapter(baselineConfig()),
                new LexicalAdapter(tunedConfig()),
                new LexicalAdapter(hybridConfig()));
    }

    /** A fresh baseline adapter instance. */
    public static RetrievalAdapter baselineAdapter() {
        return new LexicalAdapter(baselineConfig());
    }

    /** Adapter by name, or null if unknown. */
    public static RetrievalAdapter byName(String name) {
        for (RetrievalAdapter adapter : all()) {
            if (adapter.name().equals(name)) {
                return adapter;
            }
        }
        return null;
    }
}
