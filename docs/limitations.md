# Known limitations

Stated plainly, because an evaluation tool that overclaims is worse than none.

## Evaluation scope

- **Retrieval only.** Groundtruth measures whether retrieval returns relevant,
  evidence-bearing documents. It does not evaluate generated answers, faithfulness,
  or end-to-end RAG correctness. The optional `referenceAnswer` field is a
  schema placeholder reserved for a future answer-level rubric; nothing in the
  current pipeline consumes it, and no answer-level numbers are produced.
- **Dataset-relative scores.** All metrics describe behavior on the evaluated
  dataset. They are not general quality claims about a retrieval system.
- **Small synthetic corpus.** The starter corpus is 120 purpose-written
  infrastructure documents. It is designed to exercise specific failure modes
  (paraphrase misses, overlapping evidence, ordering, abstention) — not to
  simulate production traffic or content diversity.

## Labels

- 91 of 101 cases are labeled `REVIEWED` (checked against document text during
  authoring, with an automated evidence-phrase cross-check). 10 are
  `GENERATED_UNREVIEWED` candidates included to exercise unreviewed-data
  handling; their metrics are reported separately and must not be quoted as
  ground truth.
- Graded judgments (used by NDCG) exist only on ordering-sensitive cases. Their
  grades reflect "how much this specific document answers this query" as judged
  by the dataset author; independent annotator agreement has not been measured.

## Adapters

- The bundled adapters are deterministic lexical rankers (BM25 and a BM25+phrase
  variant). There is no neural/semantic retriever included, so the framework
  currently cannot demonstrate how it handles nondeterministic or
  network-dependent systems beyond the run-to-run consistency check and
  adapter contract.
- The light suffix stripper is intentionally simpler than a real stemmer;
  its behavior is documented in `TokenStream`.

## Persistence and scale

- Runs are individual JSON files (a few hundred KB each). No database; listing
  thousands of runs would be slow.
- The evaluation is in-process and single-threaded; timing measurements reflect
  this environment, not production retrieval latency.

## UI verification

- CI runs the packaged-shell contract test plus an opt-in headless Chromium
  smoke test (`-Dui.tests=true`) that filters the dataset, opens a case, opens
  a run, compares two runs, and reads the pinned baseline. The smoke test uses
  the repository workspace and committed artifacts.
- There is no Firefox/WebKit matrix and no visual-regression diffing; layout and
  styling are still verified by the committed screenshots and demo video.

## Answer-level evaluation

- Not implemented. The documented rubric is: when enabled, answers will be
  graded on (1) citation correctness against `expectedCitations`, (2) evidence
  support against `expectedEvidence`, (3) completeness against
  `referenceAnswer` — but as of this version no such scoring exists.
