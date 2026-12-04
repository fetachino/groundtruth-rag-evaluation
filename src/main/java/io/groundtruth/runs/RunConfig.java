package io.groundtruth.runs;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Configuration captured with a run so it can be reproduced exactly.
 */
public record RunConfig(
        String datasetId,
        String datasetPath,
        String corpusPath,
        String adapterName,
        Map<String, Object> adapterParameters,
        int topK,
        int[] cutoffs,
        String notes
) {
    public Map<String, Object> toMetadata() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("datasetId", datasetId);
        m.put("datasetPath", datasetPath);
        m.put("corpusPath", corpusPath);
        m.put("adapterName", adapterName);
        m.put("adapterParameters", adapterParameters);
        m.put("topK", topK);
        m.put("cutoffs", cutoffs);
        m.put("notes", notes);
        return m;
    }
}
