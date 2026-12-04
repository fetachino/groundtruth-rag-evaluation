package io.groundtruth.cli;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import io.groundtruth.compare.BaselineStore;
import io.groundtruth.dataset.Corpus;
import io.groundtruth.dataset.DatasetIo;
import io.groundtruth.dataset.EvalDataset;
import io.groundtruth.runs.RunStore;

/**
 * Resolves the standard workspace layout used by the CLI and the API:
 * datasets/, runs/, and the pinned baseline.
 */
public final class CliContext {

    public final Path root;
    public final Path datasetFile;
    public final Path corpusFile;
    public final Path runsDir;
    public final Path pinFile;
    public final Path overridesDir;

    private CliContext(Path root, Path datasetFile, Path corpusFile, Path runsDir, Path pinFile, Path overridesDir) {
        this.root = root;
        this.datasetFile = datasetFile;
        this.corpusFile = corpusFile;
        this.runsDir = runsDir;
        this.pinFile = pinFile;
        this.overridesDir = overridesDir;
    }

    public static CliContext atRoot(Path root) {
        return new CliContext(
                root,
                root.resolve("datasets/starter-dataset.json"),
                root.resolve("datasets/corpus/docs.jsonl"),
                root.resolve("runs"),
                root.resolve("datasets/baseline/pinned-baseline.json"),
                root.resolve("runs/overrides"));
    }

    public EvalDataset loadDataset() throws IOException {
        return DatasetIo.loadDataset(datasetFile);
    }

    public Corpus loadCorpus() throws IOException {
        return DatasetIo.loadCorpus(corpusFile);
    }

    public RunStore runStore() throws IOException {
        return new RunStore(runsDir);
    }

    public BaselineStore baselineStore() throws IOException {
        return new BaselineStore(pinFile, overridesDir);
    }

    public static void requireFiles(CliContext ctx) throws IOException {
        if (!Files.exists(ctx.datasetFile)) {
            throw new IOException("Dataset not found: " + ctx.datasetFile + " (run from the repository root or use --root)");
        }
        if (!Files.exists(ctx.corpusFile)) {
            throw new IOException("Corpus not found: " + ctx.corpusFile);
        }
    }
}
