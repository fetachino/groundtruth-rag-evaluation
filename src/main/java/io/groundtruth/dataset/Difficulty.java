package io.groundtruth.dataset;

/**
 * The primary difficulty facet of an evaluation case.
 */
public enum Difficulty {
    /** Query shares strong keyword overlap with the relevant document(s). */
    EASY,
    /** Query is a paraphrase or uses synonyms; keyword overlap is weak. */
    HARD,
    /** Two or more corpus documents are closely related; ranking order matters. */
    ORDERING_SENSITIVE,
    /** Multiple documents are partially relevant; evidence overlaps. */
    AMBIGUOUS,
    /** The corpus contains no document that answers the query. */
    UNANSWERABLE,
    /** Two to several documents are relevant; recall-oriented case. */
    MULTI_RELEVANT
}
