package io.groundtruth.cli;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Callable;

import io.groundtruth.compare.BaselineStore;
import io.groundtruth.compare.RunComparison;
import io.groundtruth.dataset.Corpus;
import io.groundtruth.dataset.DatasetIo;
import io.groundtruth.dataset.EvalDataset;
import io.groundtruth.dataset.LabelStatus;
import io.groundtruth.dataset.ValidationError;
import io.groundtruth.dataset.DatasetValidator;
import io.groundtruth.metrics.MetricSummary;
import io.groundtruth.retrieval.RetrievalAdapter;
import io.groundtruth.retrieval.RetrievalAdapters;
import io.groundtruth.runs.EvaluationRunner;
import io.groundtruth.runs.RunResult;
import io.groundtruth.runs.RunStore;
import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;

/**
 * The Groundtruth command line. Designed for CI: every command is deterministic,
 * machine-readable with {@code --quiet}, and returns useful exit codes
 * (0 success, 1 validation or gate failure, 2 usage error).
 */
@Command(name = "groundtruth", mixinStandardHelpOptions = true,
        version = "groundtruth 0.1.0",
        description = "Evaluation framework for retrieval pipelines and RAG applications.")
public final class GroundtruthCli {

    /** Subcommand names, used by the main dispatcher to detect CLI mode. */
    public static final List<String> COMMAND_NAMES = List.of(
            "validate", "run", "rerun", "compare", "runs", "pin-baseline", "gate",
            "export-dataset", "import-dataset", "show-run");

    private GroundtruthCli() {
    }

    public static int execute(String[] args) {
        return new CommandLine(new RootCommand()).execute(args);
    }

    public static boolean isCliCommand(String firstArg) {
        return COMMAND_NAMES.contains(firstArg);
    }

    @Command(name = "groundtruth", mixinStandardHelpOptions = true,
            subcommands = {ValidateCommand.class, RunCommand.class, RerunCommand.class, CompareCommand.class,
                    RunsCommand.class, PinBaselineCommand.class, GateCommand.class,
                    ExportDatasetCommand.class, ImportDatasetCommand.class, ShowRunCommand.class})
    public static class RootCommand implements Callable<Integer> {
        @Override
        public Integer call() {
            new CommandLine(this).usage(System.out);
            return 0;
        }
    }

    abstract static class BaseCommand implements Callable<Integer> {
        @Option(names = {"-r", "--root"}, description = "Repository root (default: current directory)")
        protected Path root;

        @Option(names = {"-q", "--quiet"}, description = "Machine-readable output only")
        protected boolean quiet;

        protected CliContext context() throws IOException {
            CliContext ctx = CliContext.atRoot(root == null ? Path.of("") : root);
            CliContext.requireFiles(ctx);
            return ctx;
        }
    }

    // ------------------------------------------------------------------ validate

    @Command(name = "validate", description = "Validate an evaluation dataset against the schema.")
    public static class ValidateCommand extends BaseCommand {
        @Option(names = {"-d", "--dataset"}, description = "Dataset JSON file")
        Path datasetFile;

        @Option(names = {"-c", "--corpus"}, description = "Corpus JSONL file")
        Path corpusFile;

        @Override
        public Integer call() {
            try {
                CliContext ctx = CliContext.atRoot(root == null ? Path.of("") : root);
                Path ds = datasetFile != null ? datasetFile : ctx.datasetFile;
                Path cp = corpusFile != null ? corpusFile : ctx.corpusFile;
                EvalDataset dataset = DatasetIo.loadDataset(ds);
                Corpus corpus = Files_$exists(cp) ? DatasetIo.loadCorpus(cp) : null;
                List<ValidationError> problems = new DatasetValidator().validate(dataset, corpus);
                long errors = problems.stream().filter(ValidationError::isError).count();
                if (!quiet) {
                    System.out.printf("Dataset: %s (%s)%n", ds, dataset.datasetId());
                    System.out.printf("Cases: %d%n", dataset.cases().size());
                    problems.forEach(p -> System.out.println("  " + p));
                    System.out.printf("%d error(s), %d warning(s)%n", errors, problems.size() - errors);
                }
                return errors == 0 ? 0 : 1;
            } catch (Exception e) {
                System.err.println("validate failed: " + e.getMessage());
                return 1;
            }
        }
    }

    private static boolean Files_$exists(Path p) {
        return java.nio.file.Files.exists(p);
    }

    // ------------------------------------------------------------------ run

    @Command(name = "run", description = "Execute an evaluation run for one or all retrieval configurations.")
    public static class RunCommand extends BaseCommand {
        @Option(names = {"-c", "--config"}, description = "Adapter config name: bm25-default, bm25-tuned, hybrid-phrase, or all")
        String configName = RetrievalAdapters.BASELINE_NAME;

        @Option(names = {"-d", "--dataset"}, description = "Dataset JSON file")
        Path datasetFile;

        @Option(names = {"-k", "--top-k"}, defaultValue = "10", description = "Results retrieved per query")
        int topK;

        @Option(names = "--param", arity = "1..*",
                description = "Override adapter parameters, e.g. --param k1=0.5 --param minScore=2.0 "
                        + "(k1, b, useStopwords, useStemming, titleBoost, phraseBoost, minScore)")
        List<String> params;

        @Override
        public Integer call() {
            try {
                CliContext ctx = context();
                List<RetrievalAdapter> adapters = new ArrayList<>();
                if (configName.equals("all")) {
                    adapters.addAll(RetrievalAdapters.all());
                } else {
                    RetrievalAdapter adapter = RetrievalAdapters.byName(configName);
                    if (adapter == null) {
                        System.err.println("Unknown config '" + configName + "'. Known: "
                                + RetrievalAdapters.all().stream().map(RetrievalAdapter::name).toList() + ", all");
                        return 2;
                    }
                    adapters.add(applyParams(adapter, params));
                }
                int[] cutoffs = io.groundtruth.metrics.MetricsEngine.DEFAULT_CUTOFFS;
                EvaluationRunner runner = new EvaluationRunner();
                RunStore store = ctx.runStore();
                for (RetrievalAdapter adapter : adapters) {
                    RunResult result = executeRun(ctx, runner, adapter, datasetFile, topK, cutoffs);
                    Path saved = store.save(result);
                    printSummary(result, saved);
                }
                return 0;
            } catch (Exception e) {
                System.err.println("run failed: " + e.getMessage());
                return 1;
            }
        }
    }

    /** Applies key=value parameter overrides on top of a named configuration. */
    static RetrievalAdapter applyParams(RetrievalAdapter adapter, List<String> params) {
        if (params == null || params.isEmpty()
                || !(adapter instanceof io.groundtruth.retrieval.LexicalAdapter lex)) {
            return adapter;
        }
        io.groundtruth.retrieval.RetrievalConfig base = lex.config();
        double k1 = base.k1(), b = base.b(), titleBoost = base.titleBoost(),
                phraseBoost = base.phraseBoost(), minScore = base.minScore();
        boolean stopwords = base.useStopwords(), stemming = base.useStemming();
        for (String p : params) {
            int eq = p.indexOf('=');
            if (eq <= 0) {
                throw new IllegalArgumentException("--param expects key=value, got: " + p);
            }
            String key = p.substring(0, eq).trim();
            String value = p.substring(eq + 1).trim();
            switch (key) {
                case "k1" -> k1 = Double.parseDouble(value);
                case "b" -> b = Double.parseDouble(value);
                case "titleBoost" -> titleBoost = Double.parseDouble(value);
                case "phraseBoost" -> phraseBoost = Double.parseDouble(value);
                case "minScore" -> minScore = Double.parseDouble(value);
                case "useStopwords" -> stopwords = Boolean.parseBoolean(value);
                case "useStemming" -> stemming = Boolean.parseBoolean(value);
                default -> throw new IllegalArgumentException("Unknown adapter parameter: " + key);
            }
        }
        String suffix = "-params" + Integer.toHexString(java.util.Objects.hash(k1, b, stopwords, stemming,
                titleBoost, phraseBoost, minScore));
        return new io.groundtruth.retrieval.LexicalAdapter(new io.groundtruth.retrieval.RetrievalConfig(
                base.name() + suffix, k1, b, stopwords, stemming, titleBoost, phraseBoost, minScore));
    }

    static RunResult executeRun(CliContext ctx, EvaluationRunner runner, RetrievalAdapter adapter,
                                Path datasetOverride, int topK, int[] cutoffs) throws IOException {
        Path ds = datasetOverride != null ? datasetOverride : ctx.datasetFile;
        EvalDataset dataset = DatasetIo.loadDataset(ds);
        Corpus corpus = ctx.loadCorpus();
        return runner.run(dataset, corpus, ds, ctx.corpusFile, adapter, topK, cutoffs, null);
    }

    static void printSummary(RunResult result, Path saved) {
        System.out.printf("Run %s saved to %s%n", result.metadata().runId(), saved == null ? "(not persisted)" : saved);
        System.out.printf("  adapter=%s dataset=%s duration=%dms consistency=%.3f%n",
                result.metadata().configuration().get("adapterName"), result.metadata().datasetId(), result.metadata().durationMs(),
                result.metadata().runToRunConsistency());
        for (MetricSummary s : result.summaries()) {
            System.out.printf("  @%d recall=%s precision=%s mrr=%s ndcg=%s evidence=%s citations=%s rejection=%s%n",
                    s.cutoff(), pct(s.recallAtK()), pct(s.precisionAtK()), pct(s.mrr()),
                    pct(s.ndcgAtK()), pct(s.evidenceCoverage()), pct(s.citationCoverage()), pct(s.unanswerableRejectionRate()));
        }
    }

    static String pct(Double v) {
        return v == null ? "n/a" : String.format("%.4f", v);
    }

    // ------------------------------------------------------------------ rerun

    @Command(name = "rerun", description = "Reproduce a stored run and verify the ranked output is identical.")
    public static class RerunCommand extends BaseCommand {
        @Parameters(index = "0", description = "Run id to reproduce")
        String runId;

        @Override
        public Integer call() {
            try {
                CliContext ctx = context();
                RunStore store = ctx.runStore();
                Optional<RunResult> stored = store.byId(runId);
                if (stored.isEmpty()) {
                    System.err.println("Unknown run id: " + runId);
                    return 2;
                }
                RunResult previous = stored.get();
                String adapterName = String.valueOf(previous.metadata().configuration().get("adapterName"));
                int topK = ((Number) previous.metadata().configuration().get("topK")).intValue();
                @SuppressWarnings("unchecked")
                List<Number> cutoffList = (List<Number>) previous.metadata().configuration().get("cutoffs");
                int[] cutoffs = cutoffList.stream().mapToInt(Number::intValue).toArray();
                EvaluationRunner runner = new EvaluationRunner();
                RunResult fresh = executeRun(ctx, runner, RetrievalAdapters.byName(adapterName), null, topK, cutoffs);

                boolean identical = sameRankings(previous, fresh);
                boolean hashesMatch = previous.metadata().datasetSha256().equals(fresh.metadata().datasetSha256())
                        && previous.metadata().corpusSha256().equals(fresh.metadata().corpusSha256());
                System.out.printf("Rerun of %s:%n", runId);
                System.out.printf("  ranked output identical: %s%n", identical);
                System.out.printf("  dataset+corpus hashes match: %s%n", hashesMatch);
                if (!identical || !hashesMatch) {
                    return 1;
                }
                return 0;
            } catch (Exception e) {
                System.err.println("rerun failed: " + e.getMessage());
                return 1;
            }
        }
    }

    static boolean sameRankings(RunResult a, RunResult b) {
        if (a.cases().size() != b.cases().size()) {
            return false;
        }
        for (int i = 0; i < a.cases().size(); i++) {
            List<String> idsA = a.cases().get(i).ranked().stream().map(r -> r.docId()).toList();
            List<String> idsB = b.cases().get(i).ranked().stream().map(r -> r.docId()).toList();
            if (!idsA.equals(idsB)) {
                return false;
            }
        }
        return true;
    }

    // ------------------------------------------------------------------ runs list / show

    @Command(name = "runs", description = "List stored evaluation runs.")
    public static class RunsCommand extends BaseCommand {
        @Override
        public Integer call() {
            try {
                RunStore store = context().runStore();
                for (RunStore.StoredRun run : store.list()) {
                    Map<String, Object> cfg = run.result().metadata().configuration();
                    System.out.printf("%s  %s  %s  dataset=%s  duration=%dms%n",
                            run.result().metadata().createdAt(), run.result().metadata().runId(),
                            cfg.get("adapterName"), run.result().metadata().datasetId(),
                            run.result().metadata().durationMs());
                }
                return 0;
            } catch (Exception e) {
                System.err.println("runs failed: " + e.getMessage());
                return 1;
            }
        }
    }

    @Command(name = "show-run", description = "Print the summary of one run.")
    public static class ShowRunCommand extends BaseCommand {
        @Parameters(index = "0", description = "Run id")
        String runId;

        @Override
        public Integer call() {
            try {
                Optional<RunResult> found = context().runStore().byId(runId);
                if (found.isEmpty()) {
                    System.err.println("Unknown run id: " + runId);
                    return 2;
                }
                printSummary(found.get(), null);
                return 0;
            } catch (Exception e) {
                System.err.println("show-run failed: " + e.getMessage());
                return 1;
            }
        }
    }

    // ------------------------------------------------------------------ compare

    @Command(name = "compare", description = "Compare two runs of the same dataset.")
    public static class CompareCommand extends BaseCommand {
        @Parameters(index = "0", description = "Older/baseline run id")
        String runA;

        @Parameters(index = "1", description = "Newer run id")
        String runB;

        @Option(names = "--threshold", defaultValue = "0.01",
                description = "Recall regression threshold (default 0.01 = 1 percentage point)")
        double threshold;

        @Override
        public Integer call() {
            try {
                RunStore store = context().runStore();
                Optional<RunResult> a = store.byId(runA), b = store.byId(runB);
                if (a.isEmpty() || b.isEmpty()) {
                    System.err.println("Unknown run id (need " + runA + " and " + runB + ")");
                    return 2;
                }
                RunComparison cmp = RunComparison.compare(a.get(), b.get(), threshold);
                System.out.printf("Compare %s -> %s (dataset %s)%n", runA, runB, cmp.datasetId());
                for (RunComparison.MetricDelta d : cmp.metricDeltas()) {
                    System.out.printf("  %-18s @%-2d %s -> %s (delta %s)%s%n",
                            d.metric(), d.cutoff(), pct(d.runAValue()), pct(d.runBValue()),
                            (d.delta() >= 0 ? "+" : "") + String.format("%.4f", d.delta()),
                            d.regression() ? "  REGRESSION" : "");
                }
                if (!cmp.caseDeltas().isEmpty()) {
                    System.out.printf("  %d case(s) with declining recall:%n", cmp.caseDeltas().size());
                    for (RunComparison.CaseDelta c : cmp.caseDeltas()) {
                        System.out.printf("    %s [%s] %s -> %s%n", c.caseId(), c.difficulty(),
                                pct(c.recallA()), pct(c.recallB()));
                    }
                }
                boolean hasRegression = cmp.metricDeltas().stream().anyMatch(RunComparison.MetricDelta::regression);
                return hasRegression ? 1 : 0;
            } catch (Exception e) {
                System.err.println("compare failed: " + e.getMessage());
                return 1;
            }
        }
    }

    // ------------------------------------------------------------------ pin-baseline

    @Command(name = "pin-baseline", description = "Pin a run as the regression-gate baseline for its dataset.")
    public static class PinBaselineCommand extends BaseCommand {
        @Parameters(index = "0", description = "Run id to pin")
        String runId;

        @Option(names = "--by", defaultValue = "groundtruth-maintainers", description = "Who pinned it")
        String pinnedBy;

        @Option(names = "--reason", required = true, description = "Why this run is the baseline")
        String reason;

        @Override
        public Integer call() {
            try {
                RunStore store = context().runStore();
                Optional<RunResult> found = store.byId(runId);
                if (found.isEmpty()) {
                    System.err.println("Unknown run id: " + runId);
                    return 2;
                }
                context().baselineStore().pin(found.get(), pinnedBy, reason);
                System.out.printf("Pinned %s as baseline for dataset %s%n",
                        runId, found.get().metadata().datasetId());
                return 0;
            } catch (Exception e) {
                System.err.println("pin-baseline failed: " + e.getMessage());
                return 1;
            }
        }
    }

    // ------------------------------------------------------------------ gate

    @Command(name = "gate", description = "CI regression gate: compare a run against the pinned baseline. "
            + "Fails when Recall@10 drops by more than the threshold, unless an override is recorded.")
    public static class GateCommand extends BaseCommand {
        @Parameters(index = "0", arity = "0..1", description = "Run id to check (default: execute a fresh baseline-config run)")
        String runId;

        @Option(names = "--threshold", defaultValue = "0.01",
                description = "Recall regression threshold (default 0.01 = 1 percentage point)")
        double threshold;

        @Option(names = "--override-reason", description = "Approve this run despite a regression; recorded in runs/overrides/")
        String overrideReason;

        @Option(names = "--approved-by", defaultValue = "unset", description = "Who approved the override")
        String approvedBy;

        @Override
        public Integer call() {
            try {
                CliContext ctx = context();
                BaselineStore baselines = ctx.baselineStore();
                Optional<BaselineStore.PinnedBaseline> pin = baselines.pinned();
                if (pin.isEmpty()) {
                    System.err.println("No baseline pinned for this repository. Pin one with pin-baseline first.");
                    return 2;
                }
                RunStore store = ctx.runStore();
                RunResult candidate;
                if (runId != null) {
                    Optional<RunResult> found = store.byId(runId);
                    if (found.isEmpty()) {
                        System.err.println("Unknown run id: " + runId);
                        return 2;
                    }
                    candidate = found.get();
                } else {
                    EvaluationRunner runner = new EvaluationRunner();
                    candidate = executeRun(ctx, runner, RetrievalAdapters.byName(RetrievalAdapters.BASELINE_NAME), null,
                            10, io.groundtruth.metrics.MetricsEngine.DEFAULT_CUTOFFS);
                    store.save(candidate);
                }
                RunResult baseline = store.byId(pin.get().runId()).orElseThrow(() ->
                        new IOException("Pinned baseline run " + pin.get().runId() + " not found in runs/"));

                RunComparison cmp = RunComparison.compare(baseline, candidate, threshold);
                RunComparison.MetricDelta gateDelta = cmp.metricDeltas().stream()
                        .filter(d -> d.metric().equals("recall") && d.cutoff() == 10).findFirst()
                        .orElseThrow(() -> new IOException("No Recall@10 in runs"));
                boolean failed = gateDelta.regression();

                System.out.printf("gate: %s vs pinned baseline %s%n", candidate.metadata().runId(), baseline.metadata().runId());
                System.out.printf("  Recall@10: %.4f -> %.4f (delta %+.4f, threshold -%.4f)%n",
                        gateDelta.runAValue(), gateDelta.runBValue(), gateDelta.delta(), threshold);

                if (!failed) {
                    System.out.println("  PASS");
                    return 0;
                }
                Optional<BaselineStore.OverrideRecord> override = baselines.overrideFor(candidate.metadata().runId());
                boolean approved = (overrideReason != null || override.isPresent());
                if (approved && overrideReason != null && override.isEmpty()) {
                    baselines.addOverride(candidate.metadata().runId(), baseline.metadata().runId(),
                            overrideReason, approvedBy);
                    System.out.printf("  Override recorded: %s (approved by %s)%n", overrideReason, approvedBy);
                }
                if (approved) {
                    System.out.println("  FAIL acknowledged via override - gate passes with recorded explanation");
                    return 0;
                }
                System.out.printf("  FAIL: Recall@10 regressed by %.4f (more than %.2f).%n", -gateDelta.delta(), threshold);
                System.out.println("  Inspect the failing cases: groundtruth show-run " + candidate.metadata().runId());
                System.out.println("  If the regression is understood and accepted, rerun the gate with "
                        + "--override-reason \"<explanation>\" --approved-by <you>.");
                return 1;
            } catch (Exception e) {
                System.err.println("gate failed: " + e.getMessage());
                return 1;
            }
        }
    }

    // ------------------------------------------------------------------ export / import

    @Command(name = "export-dataset", description = "Export a dataset to JSON (default), TSV, or JSONL.")
    public static class ExportDatasetCommand extends BaseCommand {
        @Parameters(index = "0", description = "Output file")
        Path out;

        @Option(names = {"-f", "--format"}, defaultValue = "json", description = "json | tsv | jsonl")
        String format;

        @Override
        public Integer call() {
            try {
                CliContext ctx = context();
                EvalDataset dataset = ctx.loadDataset();
                switch (format) {
                    case "json" -> DatasetIo.saveDataset(dataset, out);
                    case "jsonl" -> {
                        try (var w = java.nio.file.Files.newBufferedWriter(out)) {
                            for (var c : dataset.cases()) {
                                w.write(DatasetIo.MAPPER.writeValueAsString(Map.of(
                                        "id", c.id(), "query", c.query(),
                                        "relevantDocIds", c.relevantDocIds() == null ? List.of() : c.relevantDocIds(),
                                        "labelStatus", c.labelStatus())));
                                w.write("\n");
                            }
                        }
                    }
                    case "tsv" -> {
                        try (var w = java.nio.file.Files.newBufferedWriter(out)) {
                            w.write("id\tquery\trelevantDocIds\tdifficulty\tlabelStatus\n");
                            for (var c : dataset.cases()) {
                                w.write(c.id() + "\t" + c.query().replace('\t', ' ')
                                        + "\t" + String.join(",", c.relevantDocIds() == null ? List.of() : c.relevantDocIds())
                                        + "\t" + c.difficulty() + "\t" + c.labelStatus() + "\n");
                            }
                        }
                    }
                    default -> {
                        System.err.println("Unknown format: " + format + " (json | tsv | jsonl)");
                        return 2;
                    }
                }
                if (!quiet) {
                    System.out.println("Exported " + dataset.cases().size() + " cases to " + out + " (" + format + ")");
                }
                return 0;
            } catch (Exception e) {
                System.err.println("export-dataset failed: " + e.getMessage());
                return 1;
            }
        }
    }

    @Command(name = "import-dataset", description = "Import cases from a TSV (id, query, relevantDocIds) file. "
            + "Imported labels default to GENERATED_UNREVIEWED; use --label-status REVIEWED only when a human "
            + "has actually verified them.")
    public static class ImportDatasetCommand extends BaseCommand {
        @Parameters(index = "0", description = "Input TSV file with header: id, query, relevantDocIds")
        Path input;

        @Option(names = {"-o", "--out"}, required = true, description = "Output dataset JSON file")
        Path out;

        @Option(names = {"-n", "--name"}, defaultValue = "Imported dataset", description = "Dataset name")
        String name;

        @Option(names = "--label-status", defaultValue = "GENERATED_UNREVIEWED",
                description = "REVIEWED or GENERATED_UNREVIEWED (default)")
        String labelStatus;

        @Override
        public Integer call() {
            try {
                LabelStatus status = LabelStatus.valueOf(labelStatus);
                List<io.groundtruth.dataset.EvalCase> cases = new ArrayList<>();
                List<String> lines = java.nio.file.Files.readAllLines(input);
                for (int i = 1; i < lines.size(); i++) {
                    if (lines.get(i).isBlank()) {
                        continue;
                    }
                    String[] cols = lines.get(i).split("\t", -1);
                    List<String> relevant = cols.length > 2 && !cols[2].isBlank()
                            ? List.of(cols[2].split(",")) : List.of();
                    cases.add(new io.groundtruth.dataset.EvalCase(cols[0], cols[1],
                            relevant.isEmpty() ? io.groundtruth.dataset.Difficulty.UNANSWERABLE
                                    : io.groundtruth.dataset.Difficulty.EASY,
                            relevant, null, null, null, null, status,
                            status == LabelStatus.GENERATED_UNREVIEWED ? "imported; unreviewed candidate labels" : null));
                }
                EvalDataset dataset = new EvalDataset("1.0", "imported-" + System.currentTimeMillis(),
                        name, "Imported from " + input, "datasets/corpus/docs.jsonl", null, cases);
                DatasetIo.saveDataset(dataset, out);
                if (!quiet) {
                    System.out.println("Imported " + cases.size() + " cases as " + status + " into " + out);
                }
                return 0;
            } catch (Exception e) {
                System.err.println("import-dataset failed: " + e.getMessage());
                return 1;
            }
        }
    }
}
