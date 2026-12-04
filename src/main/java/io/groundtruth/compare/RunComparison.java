package io.groundtruth.compare;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import io.groundtruth.metrics.MetricSummary;
import io.groundtruth.runs.RunResult;

/**
 * Metric-level comparison between two runs of the same dataset.
 */
public record RunComparison(
        String runAId,
        String runBId,
        String datasetId,
        List<MetricDelta> metricDeltas,
        List<CaseDelta> caseDeltas
) {

    /** Change in one aggregate metric at one cutoff, from run A (older/baseline) to run B. */
    public record MetricDelta(
            String metric,
            int cutoff,
            Double runAValue,
            Double runBValue,
            Double delta,
            boolean regression
    ) {
    }

    /** A single case whose primary-cutoff recall got worse. */
    public record CaseDelta(
            String caseId,
            String query,
            String difficulty,
            Double recallA,
            Double recallB,
            Double delta
    ) {
    }

    public static RunComparison compare(RunResult older, RunResult newer, double recallRegressionThreshold) {
        String datasetA = older.metadata().datasetId();
        if (!datasetA.equals(newer.metadata().datasetId())) {
            throw new IllegalArgumentException("Cannot compare runs of different datasets: "
                    + datasetA + " vs " + newer.metadata().datasetId());
        }
        List<MetricDelta> deltas = new ArrayList<>();
        for (MetricSummary a : older.summaries()) {
            MetricSummary b = newer.summaries().stream()
                    .filter(s -> s.cutoff() == a.cutoff()).findFirst().orElse(null);
            if (b == null) {
                continue;
            }
            addMetricDelta(deltas, "recall", a.cutoff(), a.recallAtK(), b.recallAtK(), recallRegressionThreshold);
            addMetricDelta(deltas, "precision", a.cutoff(), a.precisionAtK(), b.precisionAtK(), recallRegressionThreshold);
            addMetricDelta(deltas, "mrr", a.cutoff(), a.mrr(), b.mrr(), recallRegressionThreshold);
            addMetricDelta(deltas, "ndcg", a.cutoff(), a.ndcgAtK(), b.ndcgAtK(), recallRegressionThreshold);
            addMetricDelta(deltas, "evidenceCoverage", a.cutoff(), a.evidenceCoverage(), b.evidenceCoverage(), recallRegressionThreshold);
            addMetricDelta(deltas, "citationCoverage", a.cutoff(), a.citationCoverage(), b.citationCoverage(), recallRegressionThreshold);
        }
        List<CaseDelta> caseDeltas = new ArrayList<>();
        for (RunResult.CaseRecord a : older.cases()) {
            RunResult.CaseRecord b = newer.cases().stream()
                    .filter(c -> c.caseId().equals(a.caseId())).findFirst().orElse(null);
            if (b == null) {
                continue;
            }
            Double ra = recallOf(a), rb = recallOf(b);
            if (ra != null && rb != null && rb < ra) {
                caseDeltas.add(new CaseDelta(a.caseId(), a.query(), a.difficulty(), ra, rb, rb - ra));
            }
        }
        caseDeltas.sort(Comparator.comparingDouble(CaseDelta::delta));
        return new RunComparison(older.metadata().runId(), newer.metadata().runId(), datasetA, deltas, caseDeltas);
    }

    private static Double recallOf(RunResult.CaseRecord c) {
        Object v = c.metricsAtPrimaryCutoff().get("recallAtK");
        return v instanceof Number n ? n.doubleValue() : null;
    }

    private static void addMetricDelta(List<MetricDelta> deltas, String metric, int cutoff,
                                       Double a, Double b, double regressionThreshold) {
        if (a == null || b == null) {
            return;
        }
        double delta = b - a;
        // Any negative delta is a decline; only declines beyond the threshold on
        // recall are hard regressions (the CI gate metric). Other declines are informational.
        boolean regression = metric.equals("recall") && delta < -regressionThreshold;
        deltas.add(new MetricDelta(metric, cutoff, a, b, delta, regression));
    }
}
