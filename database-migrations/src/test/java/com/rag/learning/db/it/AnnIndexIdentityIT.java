package com.rag.learning.db.it;

import com.rag.learning.db.cli.RagDbCli;
import com.rag.learning.db.conformance.ConformanceIssue.Code;
import com.rag.learning.db.conformance.RuntimeSchemaVerifier;
import com.rag.learning.db.contract.SchemaContract;
import com.rag.learning.db.it.DisposablePostgres.CliResult;
import com.rag.learning.db.it.DisposablePostgres.Server;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * REV-B1-05 (startup side): an ANN index is accepted only with the exact V2 definition. Wrong operator
 * class, parameters, predicate, access method, or a rival vector index refuse the service startup and fail
 * {@code validate}; only a missing or not-valid contract index is the documented degraded mode. The
 * runtime side (an index replaced after startup) is covered by demorag's RetrievalConsistencyIT.
 */
class AnnIndexIdentityIT {

    private static final String ANN = "public." + SchemaContract.ANN_INDEX;
    private static final String HALFVEC = "(embedding::halfvec(" + SchemaContract.EMBEDDING_DIMENSIONS + ")) ";
    private static String db;

    @BeforeAll
    static void migrate() throws Exception {
        DisposablePostgres.require(Server.PG17);
        db = DisposablePostgres.freshMigratedDatabase("ann_identity");
    }

    @AfterAll
    static void drop() throws Exception {
        DisposablePostgres.dropCreatedDatabases();
    }

    @AfterEach
    void restoreContractIndex() throws Exception {
        admin("DROP INDEX IF EXISTS public.document_chunks_rival_idx",
                "DROP INDEX IF EXISTS " + ANN,
                SchemaContract.ANN_INDEX_DEFINITION);
        assertThat(verifyAsReader().annIndexAvailable()).isTrue();
    }

    private static void admin(String... statements) throws SQLException {
        try (Connection c = DisposablePostgres.admin(Server.PG17, db); Statement s = c.createStatement()) {
            for (String sql : statements) {
                s.execute(sql);
            }
        }
    }

    private static RuntimeSchemaVerifier.Result verifyAsReader() throws SQLException {
        try (Connection c = DisposablePostgres.connect(db, SchemaContract.ROLE_READER)) {
            return RuntimeSchemaVerifier.verify(c, RuntimeSchemaVerifier.Access.READ_ONLY);
        }
    }

    private static String replaceAnn(String body) {
        return "CREATE INDEX " + SchemaContract.ANN_INDEX + " ON public.document_chunks " + body;
    }

    @Test
    void incorrectlyDefinedAnnIndexesRefuseStartupAndFailValidation() throws Exception {
        Map<String, List<String>> variants = new LinkedHashMap<>();
        variants.put("l2 operator class", List.of("DROP INDEX " + ANN,
                replaceAnn("USING hnsw (" + HALFVEC + "halfvec_l2_ops) WITH (m = 16, ef_construction = 64)")));
        variants.put("different HNSW parameters", List.of("DROP INDEX " + ANN,
                replaceAnn("USING hnsw (" + HALFVEC + "halfvec_cosine_ops) WITH (m = 8, ef_construction = 32)")));
        variants.put("partial index", List.of("DROP INDEX " + ANN,
                replaceAnn("USING hnsw (" + HALFVEC + "halfvec_cosine_ops) WITH (m = 16, ef_construction = 64) "
                        + "WHERE embedding IS NOT NULL")));
        variants.put("btree under the ANN name", List.of("DROP INDEX " + ANN, replaceAnn("USING btree (id)")));
        variants.put("mismatched and not valid", List.of("DROP INDEX " + ANN,
                replaceAnn("USING hnsw (" + HALFVEC + "halfvec_l2_ops) WITH (m = 16, ef_construction = 64)"),
                "UPDATE pg_index SET indisvalid = false WHERE indexrelid = '" + ANN + "'::regclass"));
        variants.put("rival vector index", List.of("CREATE INDEX document_chunks_rival_idx ON public.document_chunks "
                + "USING hnsw (" + HALFVEC + "halfvec_cosine_ops) WITH (m = 16, ef_construction = 64)"));

        for (Map.Entry<String, List<String>> variant : variants.entrySet()) {
            admin(variant.getValue().toArray(String[]::new));
            Code expected = variant.getKey().startsWith("rival") ? Code.UNEXPECTED_INDEX : Code.INDEX_MISMATCH;
            assertThatThrownBy(AnnIndexIdentityIT::verifyAsReader).as(variant.getKey())
                    .isInstanceOf(RuntimeSchemaVerifier.SchemaNotReadyException.class)
                    .satisfies(e -> assertThat(((RuntimeSchemaVerifier.SchemaNotReadyException) e).report().has(expected))
                            .as(variant.getKey() + ": " + e.getMessage()).isTrue());
            CliResult validate = DisposablePostgres.cli(db, SchemaContract.ROLE_MIGRATOR, "validate");
            assertThat(validate.exitCode()).as(variant.getKey()).isEqualTo(RagDbCli.INVALID);
            assertThat(validate.output()).contains(expected.name());
            restoreContractIndex();
        }
    }

    @Test
    void onlyAMissingOrNotValidContractIndexIsADegradedStartup() throws Exception {
        admin("UPDATE pg_index SET indisvalid = false WHERE indexrelid = '" + ANN + "'::regclass");
        assertThat(verifyAsReader().annIndexAvailable()).isFalse();
        admin("DROP INDEX " + ANN);
        assertThat(verifyAsReader().annIndexAvailable()).isFalse();
    }
}
