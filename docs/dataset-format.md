# Dataset format

Versioned JSON, schema version `1.0`. Datasets are validated strictly before any
run; validation errors abort the run.

```jsonc
{
  "formatVersion": "1.0",
  "datasetId": "starter-retrieval-v1",
  "name": "Starter retrieval evaluation dataset",
  "description": "…",
  "corpusRef": "datasets/corpus/docs.jsonl",     // relative to the repository root
  "review": {                                     // provenance of the labels as a whole
    "reviewedBy": "dataset author (manual review pass)",
    "reviewedAt": "2026-12-04",
    "reviewNotes": "…",
    "reviewedCaseCount": 91,                      // must match the case labels
    "unreviewedCaseCount": 10
  },
  "cases": [ /* EvalCase, below */ ]
}
```

## EvalCase

```jsonc
{
  "id": "q001",                        // unique in the dataset
  "query": "…",
  "difficulty": "EASY",                // EASY | HARD | MULTI_RELEVANT | ORDERING_SENSITIVE | AMBIGUOUS | UNANSWERABLE
  "relevantDocIds": ["cach-005"],      // binary relevance; empty only for UNANSWERABLE
  "gradedJudgments": [                 // optional; drives NDCG
    {"docId": "cach-005", "grade": 3, "provenance": "HUMAN_REVIEW"}
  ],
  "expectedEvidence": ["max-age"],     // phrases that must appear in retrieved document text
  "expectedCitations": ["cach-005"],   // document ids that must appear in the ranking
  "referenceAnswer": null,             // optional; reserved for answer-level evaluation
  "labelStatus": "REVIEWED",           // REVIEWED | GENERATED_UNREVIEWED
  "notes": "why these labels"
}
```

## Label provenance (important)

Groundtruth treats labels by provenance:

| labelStatus | meaning | aggregation |
|---|---|---|
| `REVIEWED` | checked by a human against actual corpus content | included in all headline metrics; per-run `recallReviewedOnly` |
| `GENERATED_UNREVIEWED` | mechanically derived candidate, NOT verified | reported separately as `recallUnreviewedOnly`; never merged into headline claims |

The starter dataset (`datasets/starter-dataset.json`) contains 101 cases:
91 reviewed and 10 generated candidates. The generator
(`scripts/build-dataset.py`) also self-checks that every `expectedEvidence`
phrase literally occurs in the text of the cited document, and CI re-verifies
that the committed dataset equals the generator output (`--check`).

## Corpus format

JSONL, one document per line:

```json
{"id": "cach-001", "title": "Cache stampede and how to prevent it", "text": "…"}
```

Ids must be unique. All dataset document references are checked against the
corpus during validation.

## Validation rules

Enforced by `DatasetValidator` (unit-tested):

- `formatVersion` must be a supported version (`1.0`).
- Unique case ids; non-empty query; known difficulty; `labelStatus` required.
- Document references (relevant, graded, citations) must exist in the corpus.
- No duplicate judgments for the same document in one case.
- Grades within 0..3; judgment provenance required.
- `UNANSWERABLE` cases must not list relevant documents.
- The `review` block counts must match the actual case label counts.

## Import and export

```bash
java -jar target/groundtruth.jar export-dataset --format tsv out.tsv
java -jar target/groundtruth.jar import-dataset new-cases.tsv --out imported.json
```

Imported labels default to `GENERATED_UNREVIEWED` and must be human-reviewed
(and flipped to `REVIEWED` only by the reviewer) before their numbers are used
for decisions.
