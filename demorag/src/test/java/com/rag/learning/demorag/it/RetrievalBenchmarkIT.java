package com.rag.learning.demorag.it;

import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import com.rag.learning.db.contract.EmbeddingVectors;
import com.rag.learning.db.contract.SchemaContract;
import com.rag.learning.db.it.DisposablePostgres;
import com.rag.learning.db.it.DisposablePostgres.Server;
import com.rag.learning.demorag.config.RetrievalProperties;
import com.rag.learning.demorag.service.ChunkResult;
import com.rag.learning.demorag.service.ChunkRetrievalService;
import com.rag.learning.demorag.service.ChunkRetrievalService.RetrievalOutcome;
import com.rag.learning.demorag.service.ChunkRetrievalService.SearchPath;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.postgresql.util.PGobject;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * M1.1-C generated-vector retrieval benchmark (AC-FR-EMB-010; DEF-002 retrieval portion). It is
 * descriptive evidence, not a performance gate: there are no latency SLAs and the only recall
 * assertion is a modest floor on the widest setting.
 *
 * <p>Corpus: {@value #POINTS} vectors of dimension 3072 generated inside a disposable PostgreSQL 17
 * database from a fixed seed ({@code setseed}, parallel query disabled): {@value #CENTRES} gaussian
 * cluster centres plus gaussian noise; even points are unit length ({@code l2_normalize}), odd points
 * are scaled to non-unit norms. The ANN index is dropped before the load and rebuilt afterwards with
 * the manual script {@code db/rag-manual/recreate-ann-index.sql} (identical to V2). {@value #QUERIES}
 * seeded queries (a centre plus fresh noise) are run through {@link ChunkRetrievalService} as the
 * {@code rag_reader} role for several (candidates, ef_search) settings and compared with the exact
 * path (recall@{@value #TOP_K}). EXPLAIN plans prove that stage 1 uses the HNSW index and that the
 * exact path does not. The report is written to {@code rag.it.report.dir} and printed as
 * {@code BENCHMARK} lines.
 */
class RetrievalBenchmarkIT {

    static final int POINTS = 10_000;
    static final int CENTRES = 50;
    static final int QUERIES = 50;
    static final int TOP_K = 10;
    static final double DATA_SEED = 0.4242;
    static final double QUERY_SEED = -0.1717;
    static final int DIM = SchemaContract.EMBEDDING_DIMENSIONS;

    static final int DEFAULT_CANDIDATES = new RetrievalProperties().getCandidates();
    static final int DEFAULT_EF_SEARCH = new RetrievalProperties().getEfSearch();

    /** (candidates, ef_search) settings; the third is the shipped default (asserted below). */
    static final int[][] SETTINGS = {{10, 10}, {20, 40}, {40, 100}, {200, 400}};

    private static String database;
    private static SingleConnectionDataSource readerDataSource;
    private static List<float[]> queries;
    private static String corpusFingerprint;
    private static double indexBuildSeconds;
    private static double loadSeconds;

    @BeforeAll
    static void generateCorpus() throws Exception {
        DisposablePostgres.require(Server.PG17);
        database = DisposablePostgres.freshMigratedDatabase("benchmark");
        try (Connection admin = DisposablePostgres.admin(Server.PG17, database); Statement s = admin.createStatement()) {
            s.execute("DROP INDEX CONCURRENTLY public." + SchemaContract.ANN_INDEX);
            s.execute("SET max_parallel_workers_per_gather = 0");
            long t0 = System.nanoTime();
            s.execute("SELECT setseed(" + DATA_SEED + ")");
            s.execute("CREATE TEMP TABLE bench_centres AS SELECT c, "
                    + "(SELECT array_agg(random_normal() ORDER BY i) FROM generate_series(1, " + DIM + ") i "
                    + "WHERE c IS NOT NULL) AS v FROM generate_series(0, " + (CENTRES - 1) + ") c ORDER BY c");
            s.execute("INSERT INTO document_master (id, filename, file_type, total_chunks) "
                    + "SELECT 'bench-doc-' || d, 'bench/synthetic-' || d || '.md', 'md', 100 "
                    + "FROM generate_series(0, " + (POINTS / 100 - 1) + ") d");
            // Correlated subqueries are re-evaluated per row, in generate_series order (no parallelism).
            s.execute("INSERT INTO document_chunks (id, document_id, chunk_index, content, embedding, embedding_profile_key) "
                    + "SELECT 'bench-' || lpad(p.n::text, 5, '0'), 'bench-doc-' || (p.n / 100), p.n % 100, "
                    + "'synthetic benchmark chunk ' || p.n, "
                    + "CASE WHEN p.n % 2 = 0 THEN l2_normalize(p.raw::vector) ELSE p.raw::vector END, "
                    + "(SELECT content_key FROM rag_config_version WHERE kind = 'EMBEDDING' AND name = 'legacy-unversioned') "
                    + "FROM (SELECT g.n, (SELECT array_agg((ce.v[i] + 0.35 * random_normal()) * g.scale ORDER BY i) "
                    + "FROM generate_series(1, " + DIM + ") i) AS raw "
                    + "FROM (SELECT n, 0.5 + 3.0 * random() AS scale FROM generate_series(0, " + (POINTS - 1) + ") n) g "
                    + "JOIN bench_centres ce ON ce.c = g.n % " + CENTRES + " ORDER BY g.n) p ORDER BY p.n");
            loadSeconds = (System.nanoTime() - t0) / 1e9;
            s.execute("ANALYZE document_chunks");

            // Rebuild the index with the operator script (session settings only, documented in the report).
            s.execute("SET maintenance_work_mem = '256MB'");
            s.execute("SET max_parallel_maintenance_workers = 0");
            long t1 = System.nanoTime();
            for (String statement : DisposablePostgres.resource("db/rag-manual/recreate-ann-index.sql")
                    .replaceAll("(?m)--.*$", "").split(";")) {
                if (!statement.isBlank()) {
                    s.execute(statement);
                }
            }
            indexBuildSeconds = (System.nanoTime() - t1) / 1e9;

            try (ResultSet rs = s.executeQuery("SELECT count(*), md5(string_agg(subvector(embedding, 1, 8)::text, ';' "
                    + "ORDER BY id COLLATE \"C\")) FROM document_chunks")) {
                rs.next();
                assertThat(rs.getInt(1)).isEqualTo(POINTS);
                corpusFingerprint = rs.getString(2);
            }

            s.execute("SELECT setseed(" + QUERY_SEED + ")");
            queries = new ArrayList<>();
            try (ResultSet rs = s.executeQuery("SELECT q.q, (SELECT array_agg(ce.v[i] + 0.35 * random_normal() ORDER BY i) "
                    + "FROM generate_series(1, " + DIM + ") i) FROM generate_series(0, " + (QUERIES - 1) + ") q(q) "
                    + "JOIN bench_centres ce ON ce.c = (q.q * 7 + 3) % " + CENTRES + " ORDER BY q.q")) {
                while (rs.next()) {
                    Double[] values = (Double[]) rs.getArray(2).getArray();
                    float[] v = new float[values.length];
                    for (int i = 0; i < v.length; i++) {
                        v[i] = values[i].floatValue();
                    }
                    queries.add(v);
                }
            }
        }
        assertThat(queries).hasSize(QUERIES);
        readerDataSource = new SingleConnectionDataSource(DisposablePostgres.url(Server.PG17, database),
                SchemaContract.ROLE_READER, DisposablePostgres.rolePassword(SchemaContract.ROLE_READER), true);
    }

    @AfterAll
    static void dropDatabases() throws Exception {
        if (readerDataSource != null) {
            readerDataSource.destroy();
        }
        DisposablePostgres.dropCreatedDatabases();
    }

    private static ChunkRetrievalService service(RetrievalProperties.Mode mode, int candidates, int efSearch) {
        RetrievalProperties p = new RetrievalProperties();
        p.setMode(mode);
        p.setTopK(TOP_K);
        p.setCandidates(candidates);
        p.setEfSearch(efSearch);
        p.setFallbackToExact(false);
        return new ChunkRetrievalService(new JdbcTemplate(readerDataSource), p,
                new DataSourceTransactionManager(readerDataSource));
    }

    private static List<String> topIds(RetrievalOutcome outcome) {
        return outcome.rankedCandidates().stream().limit(TOP_K).map(ChunkResult::getId).toList();
    }

    private static String constant(String name) throws Exception {
        Field f = ChunkRetrievalService.class.getDeclaredField(name);
        f.setAccessible(true);
        return (String) f.get(null);
    }

    private static double percentile(List<Double> sortedValues, double p) {
        int index = (int) Math.ceil(p * sortedValues.size()) - 1;
        return sortedValues.get(Math.max(0, Math.min(sortedValues.size() - 1, index)));
    }

    @Test
    void annRecallLatencyAndPlansAgainstTheExactPath() throws Exception {
        StringBuilder report = new StringBuilder();
        List<String> lines = new ArrayList<>();
        report.append("# Retrieval benchmark (generated vectors, M1.1-C)\n\n")
                .append("Descriptive evidence only: no latency SLAs. Single client, one connection, disposable ")
                .append("PostgreSQL 17 + pgvector 1.0.0 container, after a warm-up pass.\n\n")
                .append(String.format(Locale.ROOT, "- corpus: %d points x %d dims, %d clusters, even points unit-length, "
                        + "odd points non-unit (scale 0.5..3.5); data seed %s, query seed %s%n",
                        POINTS, DIM, CENTRES, DATA_SEED, QUERY_SEED))
                .append("- corpus fingerprint (md5 of the first 8 components of every vector, by id): ")
                .append(corpusFingerprint).append('\n')
                .append(String.format(Locale.ROOT, "- load %.1f s; index rebuild with recreate-ann-index.sql %.1f s "
                        + "(session maintenance_work_mem=256MB, max_parallel_maintenance_workers=0)%n", loadSeconds,
                        indexBuildSeconds))
                .append("- index: HNSW (m=16, ef_construction=64) on (embedding::halfvec(3072)) halfvec_cosine_ops\n\n");

        // Exact reference (and its latency).
        ChunkRetrievalService exact = service(RetrievalProperties.Mode.EXACT, TOP_K, TOP_K);
        for (int i = 0; i < 5; i++) {
            exact.retrieve(queries.get(i));
        }
        List<Set<String>> truth = new ArrayList<>();
        List<Double> exactMillis = new ArrayList<>();
        for (float[] q : queries) {
            long t = System.nanoTime();
            RetrievalOutcome outcome = exact.retrieve(q);
            exactMillis.add((System.nanoTime() - t) / 1e6);
            assertThat(outcome.path()).isEqualTo(SearchPath.EXACT);
            truth.add(new HashSet<>(topIds(outcome)));
        }
        exactMillis.sort(null);

        report.append("| mode | candidates | ef_search | stage-1 plan | recall@10 mean | recall@10 min | median ms | p95 ms |\n")
                .append("|---|---:|---:|---|---:|---:|---:|---:|\n");
        report.append(String.format(Locale.ROOT, "| EXACT (reference) | - | - | full scan | 1.000 | 1.000 | %.2f | %.2f |%n",
                percentile(exactMillis, 0.5), percentile(exactMillis, 0.95)));
        lines.add(String.format(Locale.ROOT, "BENCHMARK mode=EXACT median_ms=%.2f p95_ms=%.2f",
                percentile(exactMillis, 0.5), percentile(exactMillis, 0.95)));

        double defaultRecall = -1;
        boolean defaultUsesIndex = false;
        int settingsUsingIndex = 0;
        for (int[] setting : SETTINGS) {
            ChunkRetrievalService ann = service(RetrievalProperties.Mode.ANN, setting[0], setting[1]);
            for (int i = 0; i < 5; i++) {
                ann.retrieve(queries.get(i));
            }
            List<Double> millis = new ArrayList<>();
            double recallSum = 0;
            double recallMin = 1;
            for (int qi = 0; qi < QUERIES; qi++) {
                long t = System.nanoTime();
                RetrievalOutcome outcome = ann.retrieve(queries.get(qi));
                millis.add((System.nanoTime() - t) / 1e6);
                assertThat(outcome.path()).isEqualTo(SearchPath.ANN_EXACT_RERANK);
                List<String> got = topIds(outcome);
                long hits = got.stream().filter(truth.get(qi)::contains).count();
                double recall = hits / (double) TOP_K;
                recallSum += recall;
                recallMin = Math.min(recallMin, recall);
            }
            millis.sort(null);
            double recall = recallSum / QUERIES;
            boolean indexScan = stageOnePlan(setting[0], setting[1]).contains("Index Scan using " + SchemaContract.ANN_INDEX);
            settingsUsingIndex += indexScan ? 1 : 0;
            if (setting[0] == DEFAULT_CANDIDATES && setting[1] == DEFAULT_EF_SEARCH) {
                defaultRecall = recall;
                defaultUsesIndex = indexScan;
            }
            String planLabel = indexScan ? "HNSW index scan" : "no index (planner chose a scan + sort)";
            report.append(String.format(Locale.ROOT, "| ANN + exact rerank | %d | %d | %s | %.3f | %.3f | %.2f | %.2f |%n",
                    setting[0], setting[1], planLabel, recall, recallMin, percentile(millis, 0.5), percentile(millis, 0.95)));
            lines.add(String.format(Locale.ROOT,
                    "BENCHMARK mode=ANN candidates=%d ef_search=%d stage1_index_scan=%s recall@10=%.3f recall_min=%.3f median_ms=%.2f p95_ms=%.2f",
                    setting[0], setting[1], indexScan, recall, recallMin, percentile(millis, 0.5), percentile(millis, 0.95)));
        }

        // Plans, as the reader, with the same SQL and the same transaction-local settings as the service.
        String annPlan;
        String exactPlan;
        try (Connection c = DisposablePostgres.connect(database, SchemaContract.ROLE_READER)) {
            c.setAutoCommit(false);
            c.setReadOnly(true);
            String queryText = EmbeddingVectors.toPgVectorText(queries.get(0));
            try (PreparedStatement settings = c.prepareStatement(constant("ANN_SETTINGS_SQL"))) {
                settings.setString(1, "100");
                settings.executeQuery().close();
            }
            try (PreparedStatement explain = c.prepareStatement("EXPLAIN (ANALYZE, BUFFERS, COSTS OFF, TIMING OFF) "
                    + constant("ANN_CANDIDATES_SQL"))) {
                explain.setObject(1, pg("halfvec", queryText));
                explain.setInt(2, 40);
                scope(explain, 3);
                annPlan = plan(explain);
            }
            try (PreparedStatement explain = c.prepareStatement("EXPLAIN (COSTS OFF) " + constant("EXACT_SQL"))) {
                explain.setObject(1, pg("vector", queryText));
                scope(explain, 2);
                explain.setInt(4, TOP_K);
                exactPlan = plan(explain);
            }
            c.rollback();
        }
        assertThat(annPlan).contains("Index Scan using " + SchemaContract.ANN_INDEX);
        assertThat(exactPlan).doesNotContain(SchemaContract.ANN_INDEX);
        report.append("\n## Stage-1 plan (ANN candidates, ef_search=100, candidates=40)\n\n```\n").append(annPlan)
                .append("```\n\n## Exact path plan (reference, no index)\n\n```\n").append(exactPlan).append("```\n");

        // halfvec limitation: the index orders by half-precision distances; measure the deviation.
        double maxDeviation;
        try (Connection c = DisposablePostgres.connect(database, SchemaContract.ROLE_READER);
             PreparedStatement ps = c.prepareStatement("SELECT max(abs((embedding::halfvec(3072) <=> ?::halfvec(3072)) "
                     + "- (embedding <=> ?::vector))) FROM document_chunks")) {
            maxDeviation = 0;
            for (int qi = 0; qi < 5; qi++) {
                String text = EmbeddingVectors.toPgVectorText(queries.get(qi));
                ps.setObject(1, pg("halfvec", text));
                ps.setObject(2, pg("vector", text));
                try (ResultSet rs = ps.executeQuery()) {
                    rs.next();
                    maxDeviation = Math.max(maxDeviation, rs.getDouble(1));
                }
            }
        }
        lines.add(String.format(Locale.ROOT, "BENCHMARK halfvec_max_abs_cosine_distance_deviation=%.6f", maxDeviation));
        report.append(String.format(Locale.ROOT, "%n## halfvec limitations%n%n"
                + "- measured max |cosine distance(halfvec) - cosine distance(vector)| over %d points x 5 queries: %.6f%n"
                + "- halfvec stores IEEE 754 binary16 (about 3 significant decimal digits, finite range +/-65504); "
                + "embeddings outside that range are rejected (EMBEDDING_HALFVEC_OVERFLOW), never clamped.%n"
                + "- stage 1 ranks by half-precision distance only to choose candidates; stage 2 re-scores them on the "
                + "full-precision vector(3072) column, so returned distances, threshold and order are exact. A true "
                + "neighbour can still be missed when it falls outside the candidate set (recall < 1).%n"
                + "- pgvector HNSW indexes at most 4000 halfvec dimensions (2000 for vector), which is why the "
                + "index is an expression index on a halfvec cast.%n"
                + "- planner choice: with a large candidate count (LIMIT) on this corpus size the planner may "
                + "prefer a full scan + sort over the HNSW index (see the stage-1 plan column); results stay "
                + "correct but latency approaches or exceeds the exact path. Keep rag.retrieval.candidates modest "
                + "and re-check the plan for the deployed corpus.%n"
                + "- the HNSW graph build is not guaranteed to be bit-for-bit reproducible, so recall may vary "
                + "slightly between runs even with a fixed corpus.%n", POINTS, maxDeviation));

        lines.forEach(System.out::println);
        String reportDir = System.getProperty("rag.it.report.dir");
        if (reportDir != null) {
            Path dir = Path.of(reportDir);
            Files.createDirectories(dir);
            Files.writeString(dir.resolve("retrieval-benchmark.md"), report.toString(), StandardCharsets.UTF_8);
        }
        System.out.println(report);

        // Plan evidence: the shipped default and at least three settings run stage 1 on the HNSW index.
        assertThat(DEFAULT_CANDIDATES).isEqualTo(SETTINGS[2][0]);
        assertThat(DEFAULT_EF_SEARCH).isEqualTo(SETTINGS[2][1]);
        assertThat(defaultUsesIndex).as("stage 1 uses the HNSW index at the default setting").isTrue();
        assertThat(settingsUsingIndex).as("settings whose stage 1 uses the HNSW index").isGreaterThanOrEqualTo(3);
        // The only recall assertion: a modest floor at the default setting (not an SLA).
        assertThat(defaultRecall).as("recall@10 at the default setting").isGreaterThanOrEqualTo(0.9);
    }

    /** The stage-1 plan for a setting, with the service's SQL and transaction-local settings. */
    private static String stageOnePlan(int candidates, int efSearch) throws Exception {
        try (Connection c = DisposablePostgres.connect(database, SchemaContract.ROLE_READER)) {
            c.setAutoCommit(false);
            c.setReadOnly(true);
            try (PreparedStatement settings = c.prepareStatement(constant("ANN_SETTINGS_SQL"))) {
                settings.setString(1, String.valueOf(efSearch));
                settings.executeQuery().close();
            }
            try (PreparedStatement explain = c.prepareStatement("EXPLAIN (COSTS OFF) " + constant("ANN_CANDIDATES_SQL"))) {
                explain.setObject(1, pg("halfvec", EmbeddingVectors.toPgVectorText(queries.get(0))));
                explain.setInt(2, candidates);
                scope(explain, 3);
                return plan(explain);
            } finally {
                c.rollback();
            }
        }
    }

    /** Binds the M3.2 scope (the default knowledge base, anonymous) at {@code first} and {@code first + 1}. */
    private static void scope(PreparedStatement ps, int first) throws Exception {
        ps.setArray(first, ps.getConnection().createArrayOf("varchar", new String[] {"kb-default"}));
        ps.setString(first + 1, "anonymous");
    }

    private static PGobject pg(String type, String value) throws Exception {
        PGobject o = new PGobject();
        o.setType(type);
        o.setValue(value);
        return o;
    }

    private static String plan(PreparedStatement explain) throws Exception {
        StringBuilder sb = new StringBuilder();
        try (ResultSet rs = explain.executeQuery()) {
            while (rs.next()) {
                sb.append(rs.getString(1)).append('\n');
            }
        }
        return sb.toString();
    }
}
