<!-- Extract of the RetrievalBenchmarkIT report from the full local lane run on the M1.1-C code (db-it run 19). Synthetic generated vectors only. Query-vector literals in the plans are abbreviated. -->

# Retrieval benchmark (generated vectors, M1.1-C)

Descriptive evidence only: no latency SLAs. Single client, one connection, disposable PostgreSQL 17 + pgvector 1.0.0 container, after a warm-up pass.

- corpus: 10000 points x 3072 dims, 50 clusters, even points unit-length, odd points non-unit (scale 0.5..3.5); data seed 0.4242, query seed -0.1717
- corpus fingerprint (md5 of the first 8 components of every vector, by id): f347aa2126960639fde5b390c5030d7b
- load 48.4 s; index rebuild with recreate-ann-index.sql 2.7 s (session maintenance_work_mem=256MB, max_parallel_maintenance_workers=0)
- index: HNSW (m=16, ef_construction=64) on (embedding::halfvec(3072)) halfvec_cosine_ops

| mode | candidates | ef_search | stage-1 plan | recall@10 mean | recall@10 min | median ms | p95 ms |
|---|---:|---:|---|---:|---:|---:|---:|
| EXACT (reference) | - | - | full scan | 1.000 | 1.000 | 52.83 | 55.23 |
| ANN + exact rerank | 10 | 10 | HNSW index scan | 0.958 | 0.700 | 2.08 | 2.50 |
| ANN + exact rerank | 20 | 40 | HNSW index scan | 1.000 | 1.000 | 2.66 | 3.01 |
| ANN + exact rerank | 40 | 100 | HNSW index scan | 1.000 | 1.000 | 3.34 | 3.84 |
| ANN + exact rerank | 200 | 400 | no index (planner chose a scan + sort) | 1.000 | 1.000 | 212.35 | 215.80 |

## Stage-1 plan (ANN candidates, ef_search=100, candidates=40)

```
Limit (actual rows=40 loops=1)
  Buffers: shared hit=644
  ->  Index Scan using document_chunks_embedding_halfvec_cosine_idx on document_chunks dc (actual rows=40 loops=1)
        Order By: ((embedding)::halfvec(3072) <=> '[...3072 query values abbreviated...]'::halfvec(3072))
        Buffers: shared hit=644
Planning:
  Buffers: shared hit=106
Planning Time: 0.146 ms
Execution Time: 2.484 ms
```

## Exact path plan (reference, no index)

```
Limit
  ->  Sort
        Sort Key: ((dc.embedding <=> '[...3072 query values abbreviated...]'::vector)), dc.id COLLATE "C"
        ->  Hash Join
              Hash Cond: (dc.document_id = dm.id)
              ->  Seq Scan on document_chunks dc
                    Filter: ((embedding IS NOT NULL) AND ((embedding <=> '[...3072 query values abbreviated...]'::vector) <> 'NaN'::double precision))
              ->  Hash
                    ->  Seq Scan on document_master dm
```

## halfvec limitations

- measured max |cosine distance(halfvec) - cosine distance(vector)| over 10000 points x 5 queries: 0.000026
- halfvec stores IEEE 754 binary16 (about 3 significant decimal digits, finite range +/-65504); embeddings outside that range are rejected (EMBEDDING_HALFVEC_OVERFLOW), never clamped.
- stage 1 ranks by half-precision distance only to choose candidates; stage 2 re-scores them on the full-precision vector(3072) column, so returned distances, threshold and order are exact. A true neighbour can still be missed when it falls outside the candidate set (recall < 1).
- pgvector HNSW indexes at most 4000 halfvec dimensions (2000 for vector), which is why the index is an expression index on a halfvec cast.
- planner choice: with a large candidate count (LIMIT) on this corpus size the planner may prefer a full scan + sort over the HNSW index (see the stage-1 plan column); results stay correct but latency approaches or exceeds the exact path. Keep rag.retrieval.candidates modest and re-check the plan for the deployed corpus.
- the HNSW graph build is not guaranteed to be bit-for-bit reproducible, so recall may vary slightly between runs even with a fixed corpus.

```
BENCHMARK mode=EXACT median_ms=52.83 p95_ms=55.23
BENCHMARK mode=ANN candidates=10 ef_search=10 stage1_index_scan=true recall@10=0.958 recall_min=0.700 median_ms=2.08 p95_ms=2.50
BENCHMARK mode=ANN candidates=20 ef_search=40 stage1_index_scan=true recall@10=1.000 recall_min=1.000 median_ms=2.66 p95_ms=3.01
BENCHMARK mode=ANN candidates=40 ef_search=100 stage1_index_scan=true recall@10=1.000 recall_min=1.000 median_ms=3.34 p95_ms=3.84
BENCHMARK mode=ANN candidates=200 ef_search=400 stage1_index_scan=false recall@10=1.000 recall_min=1.000 median_ms=212.35 p95_ms=215.80
BENCHMARK halfvec_max_abs_cosine_distance_deviation=0.000026
```

Recall variation across runs (same corpus fingerprint, index rebuilt each run; see the last limitation): run 15: 0.952 / 1.000 / 1.000 / 1.000; run 16: 0.932 (min 0.000) / 0.980 (min 0.000) / 1.000 / 1.000; run 19: 0.958 / 1.000 / 1.000 / 1.000 for the four settings in order.
