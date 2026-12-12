package com.rag.learning.db.it;

import com.rag.learning.core.embedding.EmbeddingProfiles;
import com.rag.learning.db.cli.RagDbCli;
import com.rag.learning.db.cli.RagFlyway;
import com.rag.learning.db.conformance.ConformanceMode;
import com.rag.learning.db.conformance.ConformanceReport;
import com.rag.learning.db.conformance.SchemaConformanceChecker;
import com.rag.learning.db.contract.SchemaContract;
import com.rag.learning.db.it.DisposablePostgres.CliResult;
import com.rag.learning.db.it.DisposablePostgres.Server;
import com.rag.learning.db.verify.LogicalChecksum;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * V4 and V5 on existing data (ADR-0005, ADR-0007; AC-M3.2 migration safety), on disposable PostgreSQL 17
 * databases with synthetic rows only: the migrations are lossless (logical checksums and every vector
 * unchanged), every existing document and chunk lands in kb-default, existing embeddings are labelled with
 * the legacy profile and spans stay unknown; the composite foreign key keeps chunks in their document's
 * knowledge base; the manual rollbacks refuse to widen access and change nothing when they refuse, and
 * work in order (V5, then V4) when their preconditions hold.
 */
class KnowledgeBaseScopeMigrationIT {

    private static final String MIGRATOR = SchemaContract.ROLE_MIGRATOR;

    @BeforeAll
    static void require() {
        DisposablePostgres.require(Server.PG17);
    }

    @AfterAll
    static void drop() throws Exception {
        DisposablePostgres.dropCreatedDatabases();
    }

    private static LogicalChecksum.DatabaseChecksum checksum(String db) throws SQLException {
        try (Connection c = DisposablePostgres.admin(Server.PG17, db)) {
            return LogicalChecksum.compute(c);
        }
    }

    private static String one(Connection c, String sql) throws SQLException {
        try (Statement s = c.createStatement(); ResultSet rs = s.executeQuery(sql)) {
            return rs.next() ? rs.getString(1) : null;
        }
    }

    private static String state(Connection c, String sql) {
        try (Statement s = c.createStatement()) {
            s.execute(sql);
            return "OK";
        } catch (SQLException e) {
            return e.getSQLState();
        }
    }

    private static void runManual(String db, String script) throws Exception {
        try (Connection c = DisposablePostgres.connect(db, MIGRATOR); Statement s = c.createStatement()) {
            s.execute("SET ROLE " + SchemaContract.ROLE_SCHEMA_OWNER);
            s.execute(DisposablePostgres.resource("db/rag-manual/" + script));
        }
    }

    /** A database at V3 with a synthetic corpus (some chunks without embeddings). */
    private static String populatedAtV3(String purpose) throws Exception {
        String db = DisposablePostgres.createDatabase(Server.PG17, purpose);
        DisposablePostgres.bootstrap(db);
        RagFlyway.configure(DisposablePostgres.url(Server.PG17, db), MIGRATOR, DisposablePostgres.rolePassword(MIGRATOR))
                .target("3").load().migrate();
        try (Connection c = DisposablePostgres.connect(db, SchemaContract.ROLE_INGEST)) {
            SyntheticCorpus.insert(c, "pre_v4", 6, 5, SchemaContract.EMBEDDING_DIMENSIONS, 47);
        }
        return db;
    }

    @Test
    void v4AndV5AreLosslessOnExistingDataAndAssignTheDefaultScope() throws Exception {
        String db = populatedAtV3("v5_upgrade");
        LogicalChecksum.DatabaseChecksum before = checksum(db);
        String vectorsBefore;
        try (Connection c = DisposablePostgres.admin(Server.PG17, db)) {
            vectorsBefore = one(c, "SELECT md5(string_agg(id || ':' || coalesce(embedding::text, '-'), ',' ORDER BY id COLLATE \"C\")) "
                    + "FROM document_chunks");
        }

        CliResult migrated = DisposablePostgres.cli(db, MIGRATOR, "migrate", "--expected-database", db);
        assertThat(migrated.exitCode()).as(migrated.output()).isEqualTo(RagDbCli.OK);
        assertThat(migrated.output()).contains("2 migration(s) executed, schema version 5")
                .contains("schema conformance (FULL): CONFORMS");

        assertThat(checksum(db).differences(before)).as("existing data unchanged by V4 and V5").isEmpty();
        try (Connection c = DisposablePostgres.admin(Server.PG17, db)) {
            assertThat(one(c, "SELECT md5(string_agg(id || ':' || coalesce(embedding::text, '-'), ',' ORDER BY id COLLATE \"C\")) "
                    + "FROM document_chunks")).isEqualTo(vectorsBefore);
            assertThat(one(c, "SELECT count(*) FILTER (WHERE kb_id <> 'kb-default') FROM document_master")).isEqualTo("0");
            assertThat(one(c, "SELECT count(*) FILTER (WHERE kb_id <> 'kb-default') FROM document_chunks")).isEqualTo("0");
            assertThat(one(c, "SELECT count(*) FROM document_chunks WHERE source_start IS NOT NULL OR source_end IS NOT NULL"))
                    .isEqualTo("0");
            assertThat(one(c, "SELECT count(*) FROM document_chunks WHERE (embedding IS NULL) <> (embedding_profile_key IS NULL)"))
                    .as("exactly the embedded chunks are labelled").isEqualTo("0");
            assertThat(one(c, "SELECT string_agg(DISTINCT r.id, ',') FROM document_chunks ch JOIN rag_config_version r ON r.content_key = ch.embedding_profile_key"))
                    .isEqualTo(EmbeddingProfiles.legacyUnversioned().id());
        }
    }

    @Test
    void chunksStayInTheKnowledgeBaseOfTheirDocument() throws Exception {
        String db = DisposablePostgres.freshMigratedDatabase("v5_scope_fk");
        try (Connection c = DisposablePostgres.admin(Server.PG17, db); Statement s = c.createStatement()) {
            s.execute("INSERT INTO knowledge_base (id, name, visibility, created_by) VALUES ('kb-hr', 'HR', 'RESTRICTED', 'migration:test')");
        }
        try (Connection c = DisposablePostgres.connect(db, SchemaContract.ROLE_INGEST); Statement s = c.createStatement()) {
            s.execute("INSERT INTO document_master (id, filename, file_type, total_chunks) VALUES ('d1', 'a.md', 'md', 1)");
            assertThat(state(c, "INSERT INTO document_chunks (id, document_id, chunk_index, content, kb_id) "
                    + "VALUES ('c-x', 'd1', 0, 'x', 'kb-hr')")).as("chunk in another KB than its document").isEqualTo("23503");
            assertThat(state(c, "INSERT INTO document_chunks (id, document_id, chunk_index, content) VALUES ('c1', 'd1', 0, 'x')"))
                    .isEqualTo("OK");
            assertThat(state(c, "INSERT INTO document_master (id, filename, file_type, kb_id) VALUES ('d2', 'b.md', 'md', 'kb-nope')"))
                    .isEqualTo("23503");
            assertThat(state(c, "INSERT INTO document_chunks (id, document_id, chunk_index, content, source_start, source_end) "
                    + "VALUES ('c2', 'd1', 1, 'y', 10, 10)")).as("empty or inverted span").isEqualTo("23514");
            assertThat(state(c, "INSERT INTO document_chunks (id, document_id, chunk_index, content, source_start) "
                    + "VALUES ('c3', 'd1', 2, 'y', 3)")).as("half a span").isEqualTo("23514");
            assertThat(state(c, "INSERT INTO document_chunks (id, document_id, chunk_index, content, source_end) "
                    + "VALUES ('c3', 'd1', 2, 'y', 3)")).as("the other half").isEqualTo("23514");
            assertThat(state(c, "INSERT INTO document_chunks (id, document_id, chunk_index, content, source_start, source_end) "
                    + "VALUES ('c3', 'd1', 2, 'y', -1, 3)")).as("negative start").isEqualTo("23514");
            assertThat(state(c, "INSERT INTO document_chunks (id, document_id, chunk_index, content, source_start, source_end) "
                    + "VALUES ('c5', 'd1', 4, 'y', 0, 1)")).isEqualTo("OK");
            assertThat(state(c, "INSERT INTO document_chunks (id, document_id, chunk_index, content, embedding) "
                    + "VALUES ('c4', 'd1', 3, 'y', array_fill(0.1, ARRAY[3072])::vector)")).as("vector without profile").isEqualTo("23514");
            // Moving a document moves its chunks with it (ON UPDATE CASCADE).
            s.execute("UPDATE document_master SET kb_id = 'kb-hr' WHERE id = 'd1'");
            assertThat(one(c, "SELECT kb_id FROM document_chunks WHERE id = 'c1'")).isEqualTo("kb-hr");
        }
    }

    @Test
    void theRollbacksRefuseToWidenAccessAndThenRestoreV3AndForwardAgain() throws Exception {
        String db = populatedAtV3("v5_rollback");
        assertThat(DisposablePostgres.cli(db, MIGRATOR, "migrate", "--expected-database", db).exitCode()).isEqualTo(RagDbCli.OK);
        try (Connection c = DisposablePostgres.admin(Server.PG17, db); Statement s = c.createStatement()) {
            s.execute("INSERT INTO knowledge_base (id, name, visibility, created_by) VALUES ('kb-hr', 'HR', 'RESTRICTED', 'migration:test')");
            s.execute("UPDATE document_master SET kb_id = 'kb-hr' WHERE id = 'pre_v4-doc-0'");
        }
        assertThatThrownBy(() -> runManual(db, "rollback-v4.sql")).hasMessageContaining("V5 is still applied");

        List<String> catalog = DisposablePostgres.catalogSnapshot(Server.PG17, db);
        assertThatThrownBy(() -> runManual(db, "rollback-v5.sql")).hasMessageContaining("other than kb-default");
        assertThat(DisposablePostgres.catalogSnapshot(Server.PG17, db)).isEqualTo(catalog);

        try (Connection c = DisposablePostgres.admin(Server.PG17, db); Statement s = c.createStatement()) {
            s.execute("UPDATE document_master SET kb_id = 'kb-default' WHERE id = 'pre_v4-doc-0'");
            s.execute("DELETE FROM knowledge_base WHERE id = 'kb-hr'");
            s.execute("INSERT INTO document_acl (document_id, subject, granted_by) VALUES ('pre_v4-doc-1', 'nobody', 'migration:test')");
        }
        assertThatThrownBy(() -> runManual(db, "rollback-v5.sql")).hasMessageContaining("document ACL");
        assertThat(DisposablePostgres.catalogSnapshot(Server.PG17, db)).isEqualTo(catalog);

        try (Connection c = DisposablePostgres.admin(Server.PG17, db); Statement s = c.createStatement()) {
            s.execute("DELETE FROM document_acl");
        }
        LogicalChecksum.DatabaseChecksum before = checksum(db);
        runManual(db, "rollback-v5.sql");
        runManual(db, "rollback-v4.sql");
        try (Connection c = DisposablePostgres.admin(Server.PG17, db)) {
            assertThat(one(c, "SELECT string_agg(version, ',' ORDER BY installed_rank) FROM flyway_schema_history"))
                    .isEqualTo("1,1.1,1.2,2,3");
            ConformanceReport report = SchemaConformanceChecker.check(c, ConformanceMode.FULL);
            assertThat(report.issueCodes()).contains("HISTORY_VERSION_MISSING", "TABLE_MISSING")
                    .doesNotContain("UNEXPECTED_RELATION", "UNEXPECTED_COLUMN", "HISTORY_CHECKSUM_MISMATCH");
        }
        assertThat(checksum(db).differences(before)).as("documents, chunks and vectors kept").isEmpty();

        CliResult again = DisposablePostgres.cli(db, MIGRATOR, "migrate", "--expected-database", db);
        assertThat(again.exitCode()).as(again.output()).isEqualTo(RagDbCli.OK);
        assertThat(again.output()).contains("2 migration(s) executed, schema version 5").contains("CONFORMS");
        assertThat(checksum(db).differences(before)).isEmpty();
    }
}
