package io.groundtruth.dataset;

/**
 * A single schema or semantic problem found while validating a dataset.
 */
public record ValidationError(Severity severity, String caseId, String message) {

    public enum Severity { ERROR, WARNING }

    public boolean isError() {
        return severity == Severity.ERROR;
    }

    @Override
    public String toString() {
        return severity + (caseId == null ? "" : " [" + caseId + "]") + ": " + message;
    }
}
