# Groundtruth

Groundtruth is an evaluation framework for **retrieval pipelines and RAG
applications**. It answers a narrow question rigorously: *is this retrieval
system actually returning useful evidence, and did my change make it better or
worse?*

It gives you a versioned dataset format, deterministic evaluation runs with raw
result storage, ranking metrics (Recall@k, Precision@k, MRR, NDCG), evidence
and citation checks, run comparisons with automatic regression detection, a CI
gate that blocks Recall regressions larger than 1 percentage point, and a web
UI for inspecting datasets, runs, and individual failures.

![Groundtruth dataset inspection](docs/screenshots/homepage.png)

## Demo

**Workflow demo (89 s)** — the full loop: inspecting the dataset, running all
three configurations, comparing runs against the baseline, opening a failed
retrieval case, and watching the regression gate fail a degraded configuration:
[docs/demo-groundtruth.mp4](docs/demo-groundtruth.mp4). The scenes are captured
from the real application; the builder is
[scripts/make-demo-video.py](scripts/make-demo-video.py).

**Metrics walkthrough (3 min 47 s)** — a longer companion that explains each
number: what it measures, what it does not, and where the baseline actually
fails: [docs/metrics-walkthrough.mp4](docs/metrics-walkthrough.mp4). Every value
shown is read directly from the committed run files, so the video cannot drift
from the measured results. Builder:
[scripts/make-metrics-walkthrough.py](scripts/make-metrics-walkthrough.py).

Written form of the same material: [docs/interpreting-results.md](docs/interpreting-results.md)
and [docs/metrics.md](docs/metrics.md).

## Why

"Vibes-based" RAG tuning fails quietly: you change a prompt or a chunking
setting, spot-check two queries, and ship a regression you will not notice for
weeks. Groundtruth makes the loop explicit — a fixed reviewed dataset, a pinned
baseline run, and a gate that fails CI when quality drops — while being honest
about what retrieval metrics do and do not prove (see
[docs/limitations.md](docs/limitations.md)).

## Contents

- [Demo](#demo)
- [Metrics walkthrough](#demo)
- [Quick start](#quick-start)
- [The starter dataset](#the-starter-dataset)
- [Running experiments](#running-experiments)
- [The regression gate](#the-regression-gate)
- [The web UI](#the-web-ui)
- [Metrics](#metrics)
- [Architecture](#architecture)
- [What the metrics do not tell you](#what-the-metrics-do-not-tell-you)
- [Docker](#docker)
- [Development](#development)

## Quick start

Requirements: Java 21 (CLI, tests, server) and Maven 3.9+.

```bash
git clone https://github.com/fetachino/groundtruth-rag-evaluation.git
cd groundtruth-rag-evaluation
mvn package

# validate the dataset schema
java -jar target/groundtruth.jar validate

# run the three starter retrieval configurations
java -jar target/groundtruth.jar run -c all

# compare two runs
java -jar target/groundtruth.jar compare <runIdA> <runIdB>

# verify a run reproduces byte-identically
java -jar target/groundtruth.jar rerun <runId>

# start the inspection UI on http://localhost:8080
java -jar target/groundtruth.jar
```

## The starter dataset

`datasets/` ships a reviewed starter evaluation set: **101 query/evidence cases
over a 120-document synthetic corpus** about infrastructure engineering.

- 42 easy keyword queries, 15 hard paraphrase queries, 12 multi-relevant,
  12 ordering-sensitive (with graded judgments driving NDCG), 8 ambiguous with
  overlapping evidence, and 12 unanswerable queries (no relevant document exists).
- **91 cases are `REVIEWED`** — labels were written and checked against the
  actual document text — and **10 are `GENERATED_UNREVIEWED`** candidates that
  exercise the unreviewed-data path. The two categories are never blended:
  run summaries report `recallReviewedOnly` and `recallUnreviewedOnly` separately.
- The generator (`scripts/build-dataset.py`) self-checks every
  `expectedEvidence` phrase against the cited document text, and CI re-verifies
  that the committed dataset matches the generator output.

Dataset format and validation rules: [docs/dataset-format.md](docs/dataset-format.md).

## Running experiments

Three deterministic lexical configurations are included:

| config | what it is |
|---|---|
| `bm25-default` | plain BM25 — the **pinned baseline** |
| `bm25-tuned` | BM25 + stopword removal + light stemming + score-threshold abstention |
| `hybrid-phrase` | BM25 + query-bigram phrase bonus + title boost |

```bash
java -jar target/groundtruth.jar run -c all
```

Every run stores raw per-case ranked output with scores, full configuration,
SHA-256 hashes of dataset and corpus, environment details, timing, and a
run-to-run consistency value (1.0 for all bundled adapters — they are
deterministic, and the framework proves it on every run by executing each case
twice). Full guide: [docs/running-experiments.md](docs/running-experiments.md).

Measured on the starter dataset (from the committed runs, reproducible exactly):

| config | Recall@10 | MRR | NDCG@10 | Evidence coverage | Unanswerable rejection |
|---|---|---|---|---|---|
| bm25-default (baseline) | 0.8483 | 0.7659 | 0.7601 | 0.8924 | 0.0000 |
| bm25-tuned | 0.8970 | 0.8300 | 0.8068 | 0.9177 | 0.0833 |
| hybrid-phrase | 0.8970 | 0.8473 | 0.8192 | 0.9304 | 0.0000 |

Interpretation, including where the baseline fails and why:
[docs/interpreting-results.md](docs/interpreting-results.md).

## The regression gate

The baseline run is pinned, and CI fails when Recall@10 drops more than
1 percentage point:

```bash
java -jar target/groundtruth.jar pin-baseline <runId> --reason "…"
java -jar target/groundtruth.jar gate
```

Failing the gate is the point. The only way past it is a recorded override with
a written explanation and an approver, committed to
`runs/overrides/` so the decision survives in history:

```bash
java -jar target/groundtruth.jar gate <runId> \
  --override-reason "accepted because …" --approved-by you
```

This repository contains one override — a deliberately degraded configuration
(`minScore=4.5`, Recall@10 −1.12pp) used to prove the gate fails and the
override path works. It is labeled as a validation artifact, not an accepted
quality change.

![Run comparison showing a detected recall regression](docs/screenshots/compare-regression.png)

## The web UI

```bash
java -jar target/groundtruth.jar --server.port=8180
```

- **Dataset** — metadata, validation state, case list with difficulty/label
  filters, and per-case detail (relevant documents, expected evidence).
- **Runs** — every stored run with its aggregate metrics and run-to-run
  consistency; drill into per-case rankings, scores, and evidence checks.
- **Compare** — two runs side by side with the regression verdict and the exact
  cases that lost recall.
- **Baseline** — the pinned run and every recorded override.

Opening a failed retrieval case shows the full ranking and which evidence
phrases were missed:

![Inspecting a failed retrieval case](docs/screenshots/failed-case.png)

## Metrics

Recall@k, Precision@k, MRR, NDCG@k (graded), evidence coverage, citation
coverage, and unanswerable rejection rate — each defined precisely, with the
hand-checkable fixtures that verify the implementation, in
[docs/metrics.md](docs/metrics.md).

## What the metrics do *not* tell you

- A high score does **not** mean your RAG answers are correct. Retrieval metrics
  say nothing about prompt quality, context packing, or a hallucinating
  generator.
- Scores are dataset-relative. 0.90 Recall@10 here is not a portable quality
  rating.
- Evidence coverage depends on the phrasing of the expected phrases.
- The unanswerable rejection rate measures the score threshold's abstention,
  not comprehension.

See [docs/limitations.md](docs/limitations.md) for the complete list.

## Architecture

Single Maven module, Java 21, Spring Boot 3 for the server, picocli for the CLI.

```
io.groundtruth
├── dataset      versioned dataset model, strict validator, JSON/JSONL I/O + hashing
├── retrieval    RetrievalAdapter interface; deterministic BM25/phrase adapters
├── metrics      pure metric functions; MetricsEngine; per-cutoff aggregation
├── runs         EvaluationRunner (2-pass consistency check), file-based RunStore
├── compare      RunComparison + BaselineStore (pinning and overrides)
├── cli          picocli commands: validate/run/rerun/compare/runs/pin-baseline/gate/import/export
└── api          Spring MVC controllers + static inspection UI
```

Data flow: dataset + corpus are loaded and validated → the adapter ranks every
case twice (consistency check) → metrics are computed from raw rankings →
metadata, configuration, hashes, environment, timings, and raw output are
persisted as one self-contained JSON run. Comparisons and the gate operate on
stored runs, so every number is recomputable from committed artifacts.

## Docker

```bash
docker compose up          # serves the UI on :8080 with the repo mounted at /data
docker compose run --rm groundtruth run -c all
```

The image sets `GROUNDTRUTH_ROOT=/data` and runs with the repository mounted
there. Both the CLI and the server resolve the workspace from that variable
(or from `--root` / `-Dgroundtruth.root=…`), so the container reads and writes
the same `datasets/` and `runs/` directories as the host.

## Development

```bash
mvn test                   # 63 tests: metrics, validation, adapters, CLI, API, UI shell
                           # (2 headless-Chromium smoke tests are skipped unless -Dui.tests=true)
mvn -Dui.tests=true -Dtest=UiBrowserTest test   # real-browser smoke test; needs Chrome
python scripts/build-dataset.py            # regenerate dataset (self-checking)
python scripts/build-dataset.py --check    # verify committed dataset == generator output
```

Tests verify metric math against hand-computed fixtures, reject malformed
datasets (duplicate ids/judgments, out-of-range grades, unknown doc ids, provenance
mismatches), prove adapter determinism and abstention, exercise the full CLI
workflow including the gate failing and the override path, cover the REST API,
contract-test the packaged UI shell (all four views, assets, and the API routes
the script calls), and optionally drive a real headless Chromium through
dataset filtering, case/run detail, comparison, and the pinned baseline.
Repository integration tests skip with an explicit message if the dataset files
are absent.

License: [Apache-2.0](LICENSE).
