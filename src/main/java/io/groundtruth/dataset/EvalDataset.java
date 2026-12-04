package io.groundtruth.dataset;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * A versioned evaluation dataset. {@code formatVersion} identifies the schema so
 * old datasets keep loading (and can be migrated) as the format evolves.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record EvalDataset(
        String formatVersion,
        String datasetId,
        String name,
        String description,
        String corpusRef,
        ReviewInfo review,
        List<EvalCase> cases
) {

    /** Records the review provenance of the dataset as a whole. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ReviewInfo(
            String reviewedBy,
            String reviewedAt,
            String reviewNotes,
            int reviewedCaseCount,
            int unreviewedCaseCount
    ) {
    }
}
