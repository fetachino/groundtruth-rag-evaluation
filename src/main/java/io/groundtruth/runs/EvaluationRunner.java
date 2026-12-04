package io.groundtruth.runs;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import io.groundtruth.dataset.Corpus;
import io.groundtruth.dataset.DatasetIo;
import io.groundtruth.dataset.EvalCase;
import io.groundtruth.dataset.EvalDataset;
import io.groundtruth.metrics.CaseEvaluation;
import io.groundtruth.metrics.MetricSummary;
import io.groundtruth.metrics.MetricsEngine;
import io.groundtruth.retrieval.RetrievalAdapter;
import io.groundtruth.retrieval.RetrievalResult;

/**
 * Executes one evaluation run: loads dataset + corpus, ranks every case twice
 * (run-to-run consistency check), computes metrics at every cutoff, and captures
 * metadata, configuration, environment, and timing.
 */
public final class EvaluationRunner {

    private final MetricsEngine metricsEngine = new MetricsEngine();

    public RunResult run(EvalDataset dataset, Corpus corpus, Path datasetFile, Path corpusFile,
                         RetrievalAdapter adapter, int topK, int[] cutoffs, String notes) throws IOException {

        long started = System.currentTimeMillis();
        List<CaseEvaluation[]> evaluationsPerCase = new ArrayList<>();
        List<List<RetrievalResult>> firstPass = new ArrayList<>();
        List<List<RetrievalResult>> secondPass = new ArrayList<>();
        int consistentCases = 0;

        for (EvalCase c : dataset.cases()) {
            List<RetrievalResult> r1 = adapter.retrieve(corpus, c.query(), topK);
            List<RetrievalResult> r2 = adapter.retrieve(corpus, c.query(), topK);
            firstPass.add(r1);
            secondPass.add(r2);
            if (sameRanking(r1, r2)) {
                consistentCases++;
            }
            evaluationsPerCase.add(metricsEngine.evaluateCase(c, corpus, r1, cutoffs).toArray(new CaseEvaluation[0]));
        }

        double consistency = dataset.cases().isEmpty() ? 1.0 : (double) consistentCases / dataset.cases().size();

        List<MetricSummary> summaries = aggregate(dataset, corpus, firstPass, evaluationsPerCase, cutoffs);
        long duration = System.currentTimeMillis() - started;

        RunConfig config = new RunConfig(
                dataset.datasetId(), datasetFile.toString(), corpusFile.toString(),
                adapter.name(), adapterConfig(adapter), topK, cutoffs, notes);

        RunMetadata metadata = new RunMetadata(
                UUID.randomUUID().toString().substring(0, 8),
                Instant.now().toString(),
                duration,
                dataset.datasetId(),
                DatasetIo.sha256(datasetFile),
                DatasetIo.sha256(corpusFile),
                config.toMetadata(),
                environment(),
                consistency,
                null,
                null);

        List<RunResult.CaseRecord> records = new ArrayList<>();
        int primaryIdx = cutoffs.length - 1;
        for (int i = 0; i < dataset.cases().size(); i++) {
            EvalCase c = dataset.cases().get(i);
            CaseEvaluation[] evals = evaluationsPerCase.get(i);
            Map<String, Object> primary = new LinkedHashMap<>();
            primary.put("recallAtK", evals[primaryIdx].recallAtK());
            primary.put("precisionAtK", evals[primaryIdx].precisionAtK());
            primary.put("reciprocalRank", evals[primaryIdx].reciprocalRank());
            primary.put("ndcgAtK", evals[primaryIdx].ndcgAtK());
            primary.put("evidenceCoverage", evals[primaryIdx].evidenceCoverage());
            primary.put("citationCoverage", evals[primaryIdx].citationCoverage());
            records.add(new RunResult.CaseRecord(c.id(), c.query(),
                    c.difficulty() == null ? null : c.difficulty().name(),
                    firstPass.get(i), primary, List.of(evals)));
        }

        return new RunResult(metadata, summaries, records);
    }

    /** Mean metrics per cutoff, with a per-difficulty breakdown and unanswerable handling. */
    private List<MetricSummary> aggregate(EvalDataset dataset, Corpus corpus,
                                          List<List<RetrievalResult>> firstPass,
                                          List<CaseEvaluation[]> evalsPerCase, int[] cutoffs) {
        List<MetricSummary> summaries = new ArrayList<>();
        for (int ci = 0; ci < cutoffs.length; ci++) {
            int k = cutoffs[ci];
            List<Double> recalls = new ArrayList<>(), precisions = new ArrayList<>(),
                    rrs = new ArrayList<>(), ndcgs = new ArrayList<>(), evidences = new ArrayList<>(),
                    citations = new ArrayList<>();
            List<Double> reviewedRecall = new ArrayList<>(), unreviewedRecall = new ArrayList<>();
            Map<String, List<Double>> diffRecall = new LinkedHashMap<>();
            Map<String, List<Double>> diffPrecision = new LinkedHashMap<>();
            Map<String, List<Double>> diffMrr = new LinkedHashMap<>();
            Map<String, List<Double>> diffNdcg = new LinkedHashMap<>();
            Map<String, Integer> diffCounts = new LinkedHashMap<>();
            int unanswerable = 0, rejected = 0;

            for (int i = 0; i < dataset.cases().size(); i++) {
                EvalCase c = dataset.cases().get(i);
                CaseEvaluation e = evalsPerCase.get(i)[ci];
                boolean unans = c.difficulty() == io.groundtruth.dataset.Difficulty.UNANSWERABLE;
                if (unans) {
                    unanswerable++;
                    if (firstPass.get(i).isEmpty()) {
                        rejected++;
                    }
                } else {
                    if (!Double.isNaN(e.recallAtK())) recalls.add(e.recallAtK());
                    if (!Double.isNaN(e.precisionAtK())) precisions.add(e.precisionAtK());
                    if (!Double.isNaN(e.reciprocalRank())) rrs.add(e.reciprocalRank());
                    if (!Double.isNaN(e.ndcgAtK())) ndcgs.add(e.ndcgAtK());
                    if (c.labelStatus() == io.groundtruth.dataset.LabelStatus.REVIEWED
                            && !Double.isNaN(e.recallAtK())) {
                        reviewedRecall.add(e.recallAtK());
                    }
                    if (c.labelStatus() == io.groundtruth.dataset.LabelStatus.GENERATED_UNREVIEWED
                            && !Double.isNaN(e.recallAtK())) {
                        unreviewedRecall.add(e.recallAtK());
                    }
                }
                if (!Double.isNaN(e.evidenceCoverage())) evidences.add(e.evidenceCoverage());
                if (!Double.isNaN(e.citationCoverage())) citations.add(e.citationCoverage());

                String diff = c.difficulty() == null ? "UNSPECIFIED" : c.difficulty().name();
                if (!unans) {
                    diffCounts.merge(diff, 1, Integer::sum);
                    if (!Double.isNaN(e.recallAtK())) diffRecall.computeIfAbsent(diff, x -> new ArrayList<>()).add(e.recallAtK());
                    if (!Double.isNaN(e.precisionAtK())) diffPrecision.computeIfAbsent(diff, x -> new ArrayList<>()).add(e.precisionAtK());
                    if (!Double.isNaN(e.reciprocalRank())) diffMrr.computeIfAbsent(diff, x -> new ArrayList<>()).add(e.reciprocalRank());
                    if (!Double.isNaN(e.ndcgAtK())) diffNdcg.computeIfAbsent(diff, x -> new ArrayList<>()).add(e.ndcgAtK());
                }
            }

            Map<String, MetricSummary.DifficultySummary> byDifficulty = new LinkedHashMap<>();
            for (String diff : diffCounts.keySet()) {
                byDifficulty.put(diff, new MetricSummary.DifficultySummary(
                        diffCounts.get(diff), mean(diffRecall.get(diff)), mean(diffPrecision.get(diff)),
                        mean(diffMrr.get(diff)), mean(diffNdcg.get(diff))));
            }

            summaries.add(new MetricSummary(k,
                    dataset.cases().size() - unanswerable, unanswerable,
                    mean(recalls), mean(precisions), mean(rrs), mean(ndcgs),
                    mean(evidences), mean(citations),
                    unanswerable == 0 ? null : (double) rejected / unanswerable,
                    mean(reviewedRecall), mean(unreviewedRecall), byDifficulty));
        }
        return summaries;
    }

    private static Double mean(List<Double> values) {
        if (values == null || values.isEmpty()) {
            return null;
        }
        return values.stream().mapToDouble(Double::doubleValue).average().orElse(Double.NaN);
    }

    private static boolean sameRanking(List<RetrievalResult> a, List<RetrievalResult> b) {
        if (a.size() != b.size()) {
            return false;
        }
        for (int i = 0; i < a.size(); i++) {
            if (!a.get(i).docId().equals(b.get(i).docId())) {
                return false;
            }
        }
        return true;
    }

    private static Map<String, Object> adapterConfig(RetrievalAdapter adapter) {
        if (adapter instanceof io.groundtruth.retrieval.LexicalAdapter lex) {
            return lex.config().toMetadata();
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", adapter.name());
        return m;
    }

    static Map<String, Object> environment() {
        Map<String, Object> env = new LinkedHashMap<>();
        env.put("javaVersion", System.getProperty("java.version"));
        env.put("javaVendor", System.getProperty("java.vendor"));
        env.put("osName", System.getProperty("os.name"));
        env.put("osVersion", System.getProperty("os.version"));
        env.put("osArch", System.getProperty("os.arch"));
        env.put("user", System.getProperty("user.name"));
        env.put("host", hostName());
        return env;
    }

    private static String hostName() {
        try {
            return java.net.InetAddress.getLocalHost().getHostName();
        } catch (Exception e) {
            return "unknown";
        }
    }
}
