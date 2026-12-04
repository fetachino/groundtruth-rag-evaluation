package io.groundtruth.dataset;

/**
 * Provenance of the relevance labels attached to an evaluation case.
 *
 * <p>Groundtruth refuses to blur these categories. A {@link #REVIEWED} label has been
 * checked by a human against the corpus document content. A {@link #GENERATED_UNREVIEWED}
 * label was produced automatically (for example by a heuristic or a candidate generator)
 * and has not been verified; aggregation over unreviewed cases must be reported
 * separately and can never be presented as ground truth.</p>
 */
public enum LabelStatus {
    /** Checked by a human reviewer against actual corpus content. */
    REVIEWED,
    /** Auto-generated candidate label that has NOT been verified by a human. */
    GENERATED_UNREVIEWED
}
