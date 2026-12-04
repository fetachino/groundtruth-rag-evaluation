# Running experiments

## Build

```bash
mvn package            # produces target/groundtruth.jar
```

Requires Java 21. Everything below assumes the repository root as the working
directory (or pass `--root <path>`).

## Validate a dataset

```bash
java -jar target/groundtruth.jar validate
```

Exit 0 on success; exit 1 with a list of problems otherwise.

## Execute evaluation runs

The three starter configurations are defined in `RetrievalAdapters`:

| config | summary |
|---|---|
| `bm25-default` | plain BM25 (k1=1.2, b=0.75); the **pinned baseline** |
| `bm25-tuned` | BM25 with stopwords + light stemming and a minimum-score abstention threshold |
| `hybrid-phrase` | BM25 + query-bigram bonus + title-field boost |

```bash
# one configuration
java -jar target/groundtruth.jar run -c bm25-default

# all three at once
java -jar target/groundtruth.jar run -c all

# parameter experiment on top of a named configuration
java -jar target/groundtruth.jar run -c bm25-default --param b=0.0 --param k1=0.3
```

Each run writes `runs/<timestamp>-<runId>.json` containing:

- metadata: run id, timestamp, duration, dataset + corpus SHA-256 hashes,
  full adapter configuration, environment (Java version, OS, hostname,
  OS user). Note: run files record your machine name and OS user; normalize
  those two fields before publishing to a public repository. The committed
  runs here are normalized to `workspace` — this does not affect rerun
  verification, which compares content hashes and ranked output only;
- aggregate metrics at k = 1, 3, 5, 10, with per-difficulty breakdowns,
  reviewed/unreviewed splits, and the unanswerable rejection rate;
- **raw per-case ranked output** with scores, so every metric can be recomputed
  and every failure inspected.

Run-to-run consistency: every case is executed twice in-process; the fraction of
cases with identical ranked output is stored as `runToRunConsistency`. All
starter configurations score 1.0 (fully deterministic). If you plug in a
nondeterministic adapter (e.g. a live LLM reranker), this number will show it
and exact reproducibility claims must be relaxed accordingly.

## Reproduce a stored run

```bash
java -jar target/groundtruth.jar rerun <runId>
```

Re-executes the same configuration and compares ranked output and content
hashes against the stored run. Exit 0 only if identical.

## List and inspect runs

```bash
java -jar target/groundtruth.jar runs
java -jar target/groundtruth.jar show-run <runId>
```

## Compare runs

```bash
java -jar target/groundtruth.jar compare <runA> <runB>
```

Prints per-metric deltas and the individual cases whose recall declined,
worst first. Exit 1 if a Recall regression beyond the threshold (default
0.01 = 1 percentage point) is detected.

## Pin a baseline and run the regression gate

```bash
java -jar target/groundtruth.jar pin-baseline <runId> --reason "why this run is the reference"
java -jar target/groundtruth.jar gate            # fresh run vs pinned baseline
java -jar target/groundtruth.jar gate <runId>    # check a specific run
```

The gate fails (exit 1) when Recall@10 drops by more than 1 percentage point
against the pinned baseline. Passing requires an explicit, recorded override:

```bash
java -jar target/groundtruth.jar gate <runId> \
  --override-reason "explained and accepted because …" --approved-by <name>
```

The override is written to `runs/overrides/override-<runId>.json` and committed,
so the decision survives in repository history.

## CI

`.github/workflows/ci.yml` runs tests, re-generates the dataset to prove the
committed labels match the reviewed generator output, validates the schema,
executes the regression gate against the pinned baseline, and runs an opt-in
headless Chromium smoke test of the inspection UI (`-Dui.tests=true`) on every
push and PR.

## Server and UI

```bash
java -jar target/groundtruth.jar --server.port=8180
# then open http://localhost:8180
```

The UI inspects datasets (with filters and case detail), runs (with per-case
rankings and evidence checks), comparisons (with the regression verdict), and
the baseline/override state.
