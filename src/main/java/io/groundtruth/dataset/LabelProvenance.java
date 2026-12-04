package io.groundtruth.dataset;

/**
 * Who produced a specific graded judgment.
 */
public enum LabelProvenance {
    /** Set by a human reviewer reading the document. */
    HUMAN_REVIEW,
    /** Derived automatically; must not be treated as verified. */
    GENERATED
}
