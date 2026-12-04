package io.groundtruth.dataset;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Schema and semantic checks for evaluation datasets. Validation is deliberately
 * strict: a dataset that fails validation cannot be used for evaluation runs,
 * because silent label mistakes would poison every metric downstream.
 */
public final class DatasetValidator {

    public static final List<String> SUPPORTED_FORMAT_VERSIONS = List.of("1.0");

    public List<ValidationError> validate(EvalDataset dataset, Corpus corpus) {
        List<ValidationError> errors = new ArrayList<>();

        if (dataset.formatVersion() == null || !SUPPORTED_FORMAT_VERSIONS.contains(dataset.formatVersion())) {
            errors.add(new ValidationError(ValidationError.Severity.ERROR, null,
                    "Unsupported formatVersion '" + dataset.formatVersion() + "' (supported: " + SUPPORTED_FORMAT_VERSIONS + ")"));
        }
        if (blank(dataset.datasetId())) {
            errors.add(new ValidationError(ValidationError.Severity.ERROR, null, "datasetId is required"));
        }
        if (blank(dataset.name())) {
            errors.add(new ValidationError(ValidationError.Severity.ERROR, null, "name is required"));
        }
        if (blank(dataset.corpusRef())) {
            errors.add(new ValidationError(ValidationError.Severity.ERROR, null, "corpusRef is required"));
        }
        if (dataset.cases() == null || dataset.cases().isEmpty()) {
            errors.add(new ValidationError(ValidationError.Severity.ERROR, null, "dataset must contain at least one case"));
            return errors;
        }

        Set<String> seenCaseIds = new HashSet<>();
        Set<LabelStatus> statuses = new HashSet<>();
        Map<LabelStatus, Integer> statusCounts = new LinkedHashMap<>();

        for (EvalCase c : dataset.cases()) {
            String cid = blank(c.id()) ? "<missing id>" : c.id();
            if (blank(c.id())) {
                errors.add(new ValidationError(ValidationError.Severity.ERROR, null, "case id is required"));
            } else if (!seenCaseIds.add(c.id())) {
                errors.add(new ValidationError(ValidationError.Severity.ERROR, cid, "duplicate case id"));
            }

            if (blank(c.query())) {
                errors.add(new ValidationError(ValidationError.Severity.ERROR, cid, "query is required"));
            }
            if (c.difficulty() == null) {
                errors.add(new ValidationError(ValidationError.Severity.ERROR, cid, "difficulty is required"));
            }
            if (c.labelStatus() == null) {
                errors.add(new ValidationError(ValidationError.Severity.ERROR, cid,
                        "labelStatus is required (REVIEWED or GENERATED_UNREVIEWED)"));
            } else {
                statusCounts.merge(c.labelStatus(), 1, Integer::sum);
                statuses.add(c.labelStatus());
            }

            boolean hasRelevant = c.relevantDocIds() != null && !c.relevantDocIds().isEmpty();
            boolean hasGraded = c.gradedJudgments() != null && !c.gradedJudgments().isEmpty();
            if (!hasRelevant && !hasGraded) {
                if (c.difficulty() != Difficulty.UNANSWERABLE) {
                    errors.add(new ValidationError(ValidationError.Severity.ERROR, cid,
                            "case needs relevantDocIds or gradedJudgments unless difficulty is UNANSWERABLE"));
                }
            }

            if (c.difficulty() == Difficulty.UNANSWERABLE && hasRelevant) {
                errors.add(new ValidationError(ValidationError.Severity.ERROR, cid,
                        "UNANSWERABLE case must not list relevantDocIds"));
            }

            // Document ids must exist in the corpus and never repeat.
            Set<String> seenDocIds = new HashSet<>();
            if (hasRelevant) {
                for (String docId : c.relevantDocIds()) {
                    if (blank(docId)) {
                        errors.add(new ValidationError(ValidationError.Severity.ERROR, cid, "empty relevantDocId"));
                        continue;
                    }
                    if (!seenDocIds.add(docId)) {
                        errors.add(new ValidationError(ValidationError.Severity.ERROR, cid,
                                "duplicate judgment for document '" + docId + "'"));
                    }
                    if (corpus != null && corpus.byId(docId).isEmpty()) {
                        errors.add(new ValidationError(ValidationError.Severity.ERROR, cid,
                                "relevantDocId '" + docId + "' does not exist in corpus"));
                    }
                }
            }

            if (hasGraded) {
                Set<String> seenJudged = new HashSet<>();
                for (Judgment j : c.gradedJudgments()) {
                    if (j.docId() == null || j.docId().isBlank()) {
                        errors.add(new ValidationError(ValidationError.Severity.ERROR, cid, "judgment with empty docId"));
                        continue;
                    }
                    if (!seenJudged.add(j.docId())) {
                        errors.add(new ValidationError(ValidationError.Severity.ERROR, cid,
                                "duplicate judgment for document '" + j.docId() + "'"));
                    }
                    if (j.grade() < 0 || j.grade() > 3) {
                        errors.add(new ValidationError(ValidationError.Severity.ERROR, cid,
                                "judgment grade for '" + j.docId() + "' must be within 0..3 (got " + j.grade() + ")"));
                    }
                    if (j.provenance() == null) {
                        errors.add(new ValidationError(ValidationError.Severity.ERROR, cid,
                                "judgment provenance required (HUMAN_REVIEW or GENERATED)"));
                    }
                    if (corpus != null && corpus.byId(j.docId()).isEmpty()) {
                        errors.add(new ValidationError(ValidationError.Severity.ERROR, cid,
                                "judged document '" + j.docId() + "' does not exist in corpus"));
                    }
                }
            }

            if (c.expectedEvidence() != null) {
                for (String phrase : c.expectedEvidence()) {
                    if (blank(phrase)) {
                        errors.add(new ValidationError(ValidationError.Severity.ERROR, cid, "empty expectedEvidence phrase"));
                    }
                }
            }

            if (c.expectedCitations() != null) {
                for (String docId : c.expectedCitations()) {
                    if (corpus != null && !blank(docId) && corpus.byId(docId).isEmpty()) {
                        errors.add(new ValidationError(ValidationError.Severity.ERROR, cid,
                                "expectedCitation '" + docId + "' does not exist in corpus"));
                    }
                }
            }
        }

        if (statuses.contains(LabelStatus.REVIEWED) && dataset.review() == null) {
            errors.add(new ValidationError(ValidationError.Severity.WARNING, null,
                    "dataset contains REVIEWED cases but has no review provenance block"));
        }

        int reviewed = statusCounts.getOrDefault(LabelStatus.REVIEWED, 0);
        int unreviewed = statusCounts.getOrDefault(LabelStatus.GENERATED_UNREVIEWED, 0);
        if (dataset.review() != null && (dataset.review().reviewedCaseCount() != reviewed
                || dataset.review().unreviewedCaseCount() != unreviewed)) {
            errors.add(new ValidationError(ValidationError.Severity.ERROR, null,
                    "review provenance counts (" + dataset.review().reviewedCaseCount() + " reviewed / "
                            + dataset.review().unreviewedCaseCount() + " unreviewed) do not match case labels ("
                            + reviewed + " / " + unreviewed + ")"));
        }

        return errors;
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }
}
