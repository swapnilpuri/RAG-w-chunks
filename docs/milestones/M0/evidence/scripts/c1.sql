\set ON_ERROR_STOP 0
SELECT version();
CREATE EXTENSION vector;
SELECT extversion FROM pg_extension WHERE extname='vector';
CREATE TABLE t3072 (id serial primary key, embedding vector(3072));
CREATE TABLE t1536 (id serial primary key, embedding vector(1536));
CREATE TABLE t768  (id serial primary key, embedding vector(768));
\echo '--- A: current DDL (vector(3072) HNSW ip) ---'
CREATE INDEX a_idx ON t3072 USING hnsw (embedding vector_ip_ops) WITH (m=16, ef_construction=64);
\echo '--- B: ivfflat 3072 ---'
CREATE INDEX b_idx ON t3072 USING ivfflat (embedding vector_ip_ops) WITH (lists=10);
\echo '--- C: halfvec(3072) expression HNSW ip ---'
CREATE INDEX c_idx ON t3072 USING hnsw ((embedding::halfvec(3072)) halfvec_ip_ops) WITH (m=16, ef_construction=64);
\echo '--- D: vector(1536) HNSW ip ---'
CREATE INDEX d_idx ON t1536 USING hnsw (embedding vector_ip_ops);
\echo '--- E: vector(768) HNSW ip ---'
CREATE INDEX e_idx ON t768 USING hnsw (embedding vector_ip_ops);
\echo '--- F: binary quantize 3072 expression HNSW hamming ---'
CREATE INDEX f_idx ON t3072 USING hnsw ((binary_quantize(embedding)::bit(3072)) bit_hamming_ops);
-- synthetic unit vectors
CREATE OR REPLACE FUNCTION rnd_unit(d int) RETURNS vector LANGUAGE sql AS $$
  WITH v AS (SELECT array_agg(random()-0.5) a FROM generate_series(1,d))
  SELECT l2_normalize(a::vector) FROM v $$;
INSERT INTO t3072(embedding) SELECT rnd_unit(3072) FROM generate_series(1,3000);
ANALYZE t3072;
\echo '--- sign check: <#> on unit vectors equals -(dot) ---'
WITH q AS (SELECT embedding e FROM t3072 WHERE id=1)
SELECT (SELECT e FROM q) <#> (SELECT e FROM q) AS self_neg_ip, (SELECT e FROM q) <=> (SELECT e FROM q) AS self_cos_dist;
\echo '--- plan: current query form (exact) ---'
EXPLAIN (COSTS OFF) SELECT id FROM t3072 WHERE embedding IS NOT NULL ORDER BY embedding <#> (SELECT embedding FROM t3072 WHERE id=1) LIMIT 10;
\echo '--- plan: halfvec expression query form ---'
SET hnsw.ef_search = 40;
EXPLAIN (COSTS OFF) SELECT id FROM t3072 ORDER BY embedding::halfvec(3072) <#> (SELECT embedding FROM t3072 WHERE id=1)::halfvec(3072) LIMIT 10;
\echo '--- recall@10 approx(halfvec HNSW) vs exact, 20 queries (synthetic random data; NOT representative of real embeddings) ---'
CREATE TEMP TABLE r AS
SELECT q.id qid,
  (SELECT count(*) FROM
    (SELECT id FROM t3072 ORDER BY embedding::halfvec(3072) <#> q.embedding::halfvec(3072) LIMIT 10) a
    JOIN (SELECT id FROM t3072 ORDER BY embedding <#> q.embedding LIMIT 10) e USING (id))::float/10 AS recall
FROM (SELECT id, embedding FROM t3072 WHERE id <= 20) q;
SELECT round(avg(recall)::numeric,3) avg_recall_at10, min(recall) FROM r;
\echo '--- index sizes ---'
SELECT indexrelname, pg_size_pretty(pg_relation_size(indexrelid)) FROM pg_stat_user_indexes WHERE relname='t3072';
SELECT pg_size_pretty(pg_total_relation_size('t3072')) total_t3072;
