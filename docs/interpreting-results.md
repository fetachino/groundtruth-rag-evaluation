# Interpreting results

## The starter experiment

Three configurations were evaluated on the reviewed starter dataset
(101 cases over a 120-document synthetic corpus). The pinned baseline is
`bm25-default`. Raw outputs live in `runs/`; the numbers below were produced by
the committed runs and can be regenerated exactly (see reproducibility notes).

Aggregate Recall@10 by configuration (all cases, reviewed + generated):

| config | Recall@10 | MRR | NDCG@10 | Evidence coverage | Unanswerable rejection |
|---|---|---|---|---|---|
| bm25-default (baseline) | 0.8483 | 0.7659 | 0.7601 | 0.8924 | 0.0000 |
| bm25-tuned | 0.8970 | 0.8300 | 0.8068 | 0.9177 | 0.0833 |
| hybrid-phrase | 0.8970 | 0.8473 | 0.8192 | 0.9304 | 0.0000 |

How to read this — and how *not* to:

- Stopword removal and stemming (`bm25-tuned`, `hybrid-phrase`) genuinely help
  on this dataset: paraphrase-style HARD queries use different surface forms,
  and stemming merges them with document vocabulary. That is a real, explainable
  mechanism, visible per case in the UI (e.g. HARD cases recovering relevant
  documents at @10).
- `hybrid-phrase`'s higher evidence coverage comes from phrase matching pulling
  the exact sentence-bearing document higher in the ranking.
- The unanswerable rejection rate of `bm25-tuned` (0.0833 = 1 of 12) shows the
  score threshold abstaining on one nonsense query — not that it "handles"
  unanswerable queries in general. The baseline never abstains by design.
- Do not conclude "hybrid-phrase is the better retriever" beyond this corpus and
  these 101 queries. The dataset is synthetic and small; scores are
  dataset-relative. The value is the *workflow*: a pinned baseline, reproducible
  runs, and a gate that catches quality drops automatically.

## Where the baseline loses (failures worth reading)

The `bm25-default` run's worst cases are mostly HARD (paraphrase) queries. For
example q028 ("Our microservice calls keep hanging when a dependency is slow to
start") retrieves the retry-storm document at rank 1 — topically adjacent, but
the circuit-breaker document never enters the top 10 because it shares almost no
vocabulary with the query. This is exactly the failure mode a lexical baseline
should exhibit, and each failure is inspectable in the UI with the full ranking,
scores, and evidence-phrase checks.

## Reading a comparison

`compare` (CLI or UI) shows per-metric deltas and every case whose recall
declined, worst first. Two rules matter:

- A recall drop > 1 percentage point at @10 is a **regression** and trips the
  gate. Other declines are informational; they may be acceptable trade-offs
  (e.g. precision rose while recall@1 dipped slightly).
- The per-case list is where the actual explanation lives: which queries lost
  documents, and whether the losing document matters for the product.

## Regressions in CI

The `gate` command compares a fresh run against the pinned baseline. On failure
it exits 1 and CI blocks. The only way past it is a recorded override with a
written explanation and an approver, stored in `runs/overrides/`. One such
override exists in this repository — a deliberately degraded configuration used
to validate that the gate actually fails — and it is documented as such.

## Known limits of interpretation

- Aggregate numbers mix reviewed and generated cases unless you look at the
  reviewed-only splits in the run JSON (`recallReviewedOnly`).
- Evidence coverage depends on the phrasing of `expectedEvidence`; a paraphrase
  of the same fact scores 0.
- Timing metrics (duration) measure this machine's execution of an in-process
  lexical index; they are not retrieval-server latency measurements.
