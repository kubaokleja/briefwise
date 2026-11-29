# 0035. Retrieval metrics and gate: recall@5 with the ticker filter, on path-filtered PRs

- Status: Accepted
- Date: 2026-11-28

## Context

Slice 4 builds the first filing search: vector-only, cosine, HNSW ([ADR 0030](0030-vector-storage.md)).
[DESIGN 10](../DESIGN.md#10-evaluation-strategy) plans "recall@5 ≥ agreed baseline" on the
[ADR 0034](0034-rag-golden-set.md) golden set. Several things were still open:
- the exact metric definitions;
- whether search uses the case's ticker filter;
- what makes two runs comparable;
- where the gate runs.

The eval is deterministic and costs 0. Document vectors come from the committed snapshot and query vectors from
replay fixtures ([ADR 0029](0029-embeddings-without-ollama.md)), so the eval makes no model call and the same inputs
always give the same result. DESIGN 10 says deterministic evals run on every PR.

## Options

**Metrics**
1. **recall@5 gated; hit@5, MRR and nDCG@10 reported.**
   - recall@5 per case is the share of its anchors that appear among the top-5 chunks. The eval score is the mean
     over cases.
   - hit@5 asks whether any anchor is in the top 5. MRR is 1 / the rank of the first relevant chunk. nDCG@10 is
     computed with binary relevance.
2. **hit@5 only.** Simpler, but it hides cases with several anchors where only one is found.

**Filter**
1. **Both modes, gate on the filtered one.**
   - Unfiltered: the question alone.
   - Filtered: `ticker IN (case tickers)`, which is what the UI ticker filter and the slice 6 query rewriting
     provide.
2. **Filtered only.** Cannot show how much the filter contributes.
3. **Unfiltered only.** Measures a mode the product does not use for "why is X down?".

**Comparability**
1. **Golden set only** (case count + SHA-256), as in [ADR 0022](0022-eval-baseline-comparability.md).
   - A change of model, chunker or search mode is exactly what the gate should measure. It is compared, and the
     report names the difference.
2. **Golden set + model + `chunker_version`.** Every model or chunker change would need an explicit accept, so the
   gate would not stop a switch that loses recall.

**Where it runs**
1. **PRs with a path filter, plus `workflow_dispatch`.**
2. **Every PR.** Catches indirect breakage, but adds 2–3 minutes to every PR.
3. **`workflow_dispatch` only.** A search regression could merge unnoticed.

## Decision

- **Metrics: option 1.**
  - Computed on `ANSWERABLE` and `MULTI_TICKER` cases.
  - The report also shows:
    - **ANN recall@5:** the share of the exact top 5 (index scan disabled with `SET LOCAL enable_indexscan = off`)
      that HNSW also returns. This is ADR 0030's measurement.
    - **Top-1 similarity of unanswerable cases** next to that of answerable ones, as input for the slice 7
      "I don't know" decision.
  - Misses are listed per case with the top 5 that came back.
- **Filter: option 1.** The gated metric is **recall@5, filtered**.
- **Comparability: option 1.**
  - A run is `NOT_COMPARABLE` only when the golden set differs.
  - Model, `chunker_version` and search mode are recorded, and a difference is named in the report.
- **Gate:** filtered recall@5 >= `baseline.json`, with a tolerance of 1e-9. There is no 3 pp allowance because the
  run is deterministic.
- **Verdicts** as in ADR 0022: `NO_BASELINE`, `PASSED`, `REGRESSED`, `NOT_COMPARABLE`, `BASELINE_ACCEPTED`.
  - `accept-new-baseline` applies only to a not-comparable run, so it cannot hide a regression.
  - The job exits 1 unless the verdict is `PASSED` or `BASELINE_ACCEPTED`.
- **Where: option 1.** The job `research-retrieval-eval` runs in `.github/workflows/rag-eval.yml`:
  - **Path filter:** `app/src/main/java/com/briefwise/research/**`, `evals/rag_golden.json`,
    `evals/replay/embeddings/**`, `data/embeddings/**` and `data/filings/**`, plus `workflow_dispatch` with input
    `accept_new_baseline` (false on PRs). Added when the workflow was written (2026-11-28):
    `app/src/main/resources/application-eval.yml` (the pinned corpus date) and the workflow file itself.
  - **PR comment:** one per eval, found by a hidden marker and updated. `evals.yml` moved from `--edit-last` to the
    same marker scheme, because with two evals `--edit-last` would edit whichever commented last.
  - **Setup:** a pgvector service container, `filing-ingest` from the snapshots, then the eval.
  - **Results:** written to the step summary and a PR comment.
- Reports go to `evals/results/research-retrieval/`: `latest.json`, `latest.md`, `baseline.json`, and a README with
  the metric definitions.
- **Relevance groups** (decided 2026-11-28, with ADR 0034's alternatives rule): recall@5 is the share of a case's
  companies covered in the top 5.
  - A company is covered if any chunk of any of its anchors is there.
  - For a single-company case recall@5 equals hit@5. A multi-ticker case scores 0.5 when one of two companies is
    covered.
  - nDCG credits each group once, at its first chunk.
- **Pinned eval corpus** (decided 2026-11-28): `briefwise.research.ingest.as-of` in the `eval` profile is the filing
  snapshot date (2026-11-15).
  - The selection's lookback counts back from that date, and filings filed after it are ignored.
  - **Why:** the first run showed that a load with today's date shrank the corpus from 110 to 108 filings within two
    weeks, as two November 2025 8-Ks aged out. That changed 6 case results, and an exact gate on a moving corpus
    would flap.
  - The pin is bumped together with a snapshot refresh, which re-baselines anyway. Production ingest still selects
    for today.
- **Determinism check** (2026-11-28): two databases loaded independently from the snapshots with the pin gave
  byte-identical reports, also identical to the long-lived local database.
  - pgvector draws HNSW levels at random, but at 2,295 rows with `ef_search` 100 the index returns the exact top 5
    (ANN recall@5 1.000).
  - Revisit the exact gate if the corpus grows by an order of magnitude or ANN recall drops below 1.

## Consequences

- Every later retrieval change (hybrid, rewriting, reranking, another embedding model) must keep or raise filtered
  recall@5. If one improves it, its PR commits the new `baseline.json`.
- An exact gate on float scores relies on determinism. Before the gate is relied on, two consecutive local runs must
  give identical metrics. Ties in similarity are broken by chunk id in the SQL.
- A change outside the path filter can still affect search, for example a Flyway migration or shared SQL. Such a PR
  is not gated, but `workflow_dispatch` covers it on demand.
- Each gated PR costs about 2–3 CI minutes: about 1.5 minutes for the snapshot load plus the build.
- Revisit:
  - if the golden set grows past about 100 cases;
  - if a non-deterministic step (e.g. an LLM rewriter in slice 6) enters the search path, which needs replay or a
    tolerance.
