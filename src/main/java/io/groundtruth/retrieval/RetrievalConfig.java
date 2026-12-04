package io.groundtruth.retrieval;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Parameters for a lexical retrieval configuration. Everything that influences
 * scoring lives here so run metadata can capture the exact configuration.
 */
public record RetrievalConfig(
        String name,
        double k1,
        double b,
        boolean useStopwords,
        boolean useStemming,
        double titleBoost,
        double phraseBoost,
        double minScore
) {

    /** Serializes to an ordered map for embedding in run metadata. */
    public Map<String, Object> toMetadata() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("name", name);
        map.put("k1", k1);
        map.put("b", b);
        map.put("useStopwords", useStopwords);
        map.put("useStemming", useStemming);
        map.put("titleBoost", titleBoost);
        map.put("phraseBoost", phraseBoost);
        map.put("minScore", minScore);
        return map;
    }
}
