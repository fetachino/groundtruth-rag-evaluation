package io.groundtruth.runs;

import java.util.Map;

/**
 * Everything needed to interpret and reproduce a run: identity, content hashes,
 * configuration, timestamps, and environment capture.
 */
public record RunMetadata(
        String runId,
        String createdAt,
        long durationMs,
        String datasetId,
        String datasetSha256,
        String corpusSha256,
        Map<String, Object> configuration,
        Map<String, Object> environment,
        /** Fraction of cases whose ranked output was identical across two in-process executions. */
        double runToRunConsistency,
        /** True when ranked output matched a previously stored run of the same config+dataset, if one was compared. */
        Boolean reproducedPreviousRun,
        String reproducedRunId
) {
}
