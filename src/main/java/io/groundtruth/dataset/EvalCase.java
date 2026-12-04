package io.groundtruth.dataset;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * One evaluation case: a query plus the expectations used to score retrieval output.
 *
 * <p>Fields:</p>
 * <ul>
 *   <li>{@code relevantDocIds} — binary relevant set used for Recall@k, Precision@k, MRR.</li>
 *   <li>{@code gradedJudgments} — optional graded judgments used for NDCG. When absent,
 *       binary judgments are derived from {@code relevantDocIds}.</li>
 *   <li>{@code expectedEvidence} — text snippets that must appear in the retrieved
 *       documents; drives evidence coverage.</li>
 *   <li>{@code expectedCitations} — document ids that must appear in the ranked output;
 *       drives citation mapping checks.</li>
 *   <li>{@code referenceAnswer} — optional reference answer reserved for answer-level
 *       evaluation (rubric documented in docs/metrics.md).</li>
 * </ul>
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record EvalCase(
        String id,
        String query,
        Difficulty difficulty,
        List<String> relevantDocIds,
        List<Judgment> gradedJudgments,
        List<String> expectedEvidence,
        List<String> expectedCitations,
        String referenceAnswer,
        LabelStatus labelStatus,
        String notes
) {
}
