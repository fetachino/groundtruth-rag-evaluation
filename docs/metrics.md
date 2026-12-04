# Metric definitions

Every metric below is implemented in
`src/main/java/io/groundtruth/metrics/MetricFunctions.java` and verified against
hand-computed fixtures in `MetricFunctionsTest`. Definitions and code are meant
to be read together; where a choice existed (for example graded gains), the
choice is documented here and tested in code.

## Conventions

- Ranking is 1-based. Cutoff `k` considers ranks 1..k.
- Binary relevance for Recall/Precision/MRR: a document is relevant iff its id is
  in `relevantDocIds` or it has a graded judgment with grade > 0.
- Cases with **no relevant documents** (`UNANSWERABLE`) are excluded from the
  mean of Recall/Precision/MRR/NDCG. They are reported separately through the
  unanswerable rejection rate.
- Aggregate metrics are means over evaluable cases. They describe the dataset
  they were computed on; they are not universal quality scores.

## Recall@k

```
Recall@k = |relevant ∩ top-k| / |relevant|
```

Undefined (not a number) when the case has no relevant documents; such cases are
excluded from aggregates. Hand check: relevant = {b, d, x}, top-4 = [a, b, c, d]
→ 2/3.

## Precision@k

```
Precision@k = |relevant ∩ top-k| / k
```

Note the divisor is `k`, not the number of returned results. A system that
abstains (returns fewer than k results) is therefore penalized for the missing
positions. Hand check: 1 hit in top-2 → 0.5; 1 hit in top-3 of a 2-item list → 1/3.

## MRR (mean reciprocal rank)

```
RR = 1 / rank of the first relevant document (0 if none in the returned list)
MRR = mean RR over evaluable cases
```

MRR is cutoff-independent: it scans the entire returned list, not only top-k.
The per-cutoff MRR values shown in run summaries are the same number repeated;
the compare view displays it once at @10.

## NDCG@k

Groundtruth supports graded judgments (0–3). When a case has
`gradedJudgments`, NDCG uses exponential gains:

```
gain(d) = 2^grade(d) − 1        (grade 0 documents gain 0)
DCG@k  = Σ gain(d at rank i) / log2(i + 1)
IDCG@k = same sum over the case's judged gains sorted descending
NDCG@k = DCG@k / IDCG@k
```

When no graded judgments exist, binary gains (1 for relevant) are used and NDCG
reduces to the standard binary form. Hand check (graded): a=3, b=1, ranking
[b, a] → DCG = 1/log2(2) + 7/log2(3) ≈ 5.417, IDCG = 7/log2(2) + 1/log2(3) ≈ 7.631
→ NDCG ≈ 0.710. The test suite asserts exactly this value.

## Evidence coverage

For each case, `expectedEvidence` lists phrases that must appear in the text of
retrieved documents. Matching is case-insensitive and whitespace-normalized,
over the concatenation of title and text of every retrieved document.

```
evidence coverage(case) = found phrases / expected phrases
evidence coverage(run)  = mean over cases that declare phrases
```

This checks that the *right part* of the document was retrieved, which Recall
alone does not: a document can be retrieved while the specific evidence sentence
lives in a different document.

## Citation mapping

`expectedCitations` lists document ids that must appear in the ranked output
(used as the citation set for answer generation).

```
citation coverage(case) = found citations / expected citations
```

## Unanswerable rejection rate

For `UNANSWERABLE` cases (no relevant document exists), the correct behavior for
a retrieval system that can abstain is to return nothing.

```
unanswerable rejection rate = unanswerable cases with empty top-k / unanswerable cases
```

Only the `bm25-tuned` configuration abstains (below its minimum score); the
baseline returns whatever ranks highest. The metric is reported per run and is
`null` for runs with no unanswerable cases.

## What these metrics do NOT measure

- They do not measure whether a generated answer is correct, fluent, or
  faithfully grounded — only that retrieval returned relevant/evidence-bearing
  documents.
- They do not measure overall RAG correctness. A perfect retrieval score with a
  bad prompt, bad context packing, or hallucinating generator still produces a
  bad RAG system.
- Aggregate numbers are dataset-relative: they say how the configuration behaves
  on *this* corpus and *these* queries, nothing more.
- `bm25-tuned`'s high unanswerable rejection rate comes from its score
  threshold, which is a design choice, not evidence of general superiority.
