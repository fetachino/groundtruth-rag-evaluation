package io.groundtruth.dataset;

import java.util.List;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Validation rules exercised with malformed datasets. */
class DatasetValidatorTest {

    private static final Corpus CORPUS = new Corpus(List.of(
            new CorpusDocument("d1", "Doc one", "alpha beta"),
            new CorpusDocument("d2", "Doc two", "gamma delta")));

    private EvalDataset dataset(EvalCase... cases) {
        return new EvalDataset("1.0", "test-ds", "Test", "desc", "corpus.jsonl", null, List.of(cases));
    }

    private static EvalCase validCase(String id) {
        return new EvalCase(id, "some query", Difficulty.EASY, List.of("d1"), null,
                List.of("alpha"), List.of("d1"), null, LabelStatus.REVIEWED, null);
    }

    private List<String> errorMessages(EvalDataset ds) {
        return new DatasetValidator().validate(ds, CORPUS).stream()
                .filter(ValidationError::isError)
                .map(ValidationError::toString)
                .collect(Collectors.toList());
    }

    @Test
    void acceptsValidDataset() {
        assertEquals(List.of(), errorMessages(dataset(validCase("q1"), validCase("q2"))));
    }

    @Test
    void rejectsUnsupportedFormatVersion() {
        var ds = new EvalDataset("0.9", "id", "n", "d", "c", null, List.of(validCase("q1")));
        assertTrue(errorMessages(ds).stream().anyMatch(m -> m.contains("Unsupported formatVersion")));
    }

    @Test
    void rejectsDuplicateCaseIds() {
        assertTrue(errorMessages(dataset(validCase("q1"), validCase("q1")))
                .stream().anyMatch(m -> m.contains("duplicate case id")));
    }

    @Test
    void rejectsMissingCaseIdAndEmptyQuery() {
        EvalCase bad = new EvalCase("", "  ", Difficulty.EASY, List.of("d1"), null, null, null, null,
                LabelStatus.REVIEWED, null);
        var errors = errorMessages(dataset(bad));
        assertTrue(errors.stream().anyMatch(m -> m.contains("case id is required")));
        assertTrue(errors.stream().anyMatch(m -> m.contains("query is required")));
    }

    @Test
    void rejectsUnknownCorpusDocumentIds() {
        EvalCase bad = new EvalCase("q1", "q", Difficulty.EASY, List.of("nope"), null, null, null, null,
                LabelStatus.REVIEWED, null);
        assertTrue(errorMessages(dataset(bad)).stream().anyMatch(m -> m.contains("does not exist in corpus")));
    }

    @Test
    void rejectsDuplicateJudgmentsForSameDocument() {
        EvalCase bad = new EvalCase("q1", "q", Difficulty.EASY, List.of("d1", "d1"), null, null, null, null,
                LabelStatus.REVIEWED, null);
        assertTrue(errorMessages(dataset(bad)).stream().anyMatch(m -> m.contains("duplicate judgment")));
    }

    @Test
    void rejectsGradesOutsideRange() {
        var bad = new EvalCase("q1", "q", Difficulty.EASY, null,
                List.of(new Judgment("d1", 5, LabelProvenance.HUMAN_REVIEW)), null, null, null,
                LabelStatus.REVIEWED, null);
        assertTrue(errorMessages(dataset(bad)).stream().anyMatch(m -> m.contains("within 0..3")));
    }

    @Test
    void rejectsUnanswerableCaseWithRelevantDocs() {
        var bad = new EvalCase("q1", "q", Difficulty.UNANSWERABLE, List.of("d1"), null, null, null, null,
                LabelStatus.REVIEWED, null);
        assertTrue(errorMessages(dataset(bad)).stream().anyMatch(m -> m.contains("UNANSWERABLE")));
    }

    @Test
    void allowsUnanswerableCaseWithoutRelevantDocs() {
        var ok = new EvalCase("q1", "q", Difficulty.UNANSWERABLE, List.of(), null, List.of(), null, null,
                LabelStatus.REVIEWED, null);
        assertEquals(List.of(), errorMessages(dataset(ok)));
    }

    @Test
    void requiresLabelStatus() {
        var bad = new EvalCase("q1", "q", Difficulty.EASY, List.of("d1"), null, null, null, null, null, null);
        assertTrue(errorMessages(dataset(bad)).stream().anyMatch(m -> m.contains("labelStatus is required")));
    }

    @Test
    void rejectsReviewProvenanceCountMismatch() {
        var ds = new EvalDataset("1.0", "id", "n", "d", "c",
                new EvalDataset.ReviewInfo("reviewer", "2026-12-04", "", 5, 0),
                List.of(validCase("q1")));
        assertTrue(errorMessages(ds).stream().anyMatch(m -> m.contains("do not match case labels")));
    }

    @Test
    void warnsWhenReviewedCasesLackProvenanceBlock() {
        var problems = new DatasetValidator().validate(dataset(validCase("q1")), CORPUS);
        assertTrue(problems.stream().anyMatch(p -> !p.isError() && p.message().contains("review provenance")));
    }

    @Test
    void rejectsDatasetWithoutCases() {
        var problems = new DatasetValidator().validate(
                new EvalDataset("1.0", "id", "n", "d", "c", null, List.of()), CORPUS);
        assertTrue(problems.stream().anyMatch(ValidationError::isError));
    }
}
