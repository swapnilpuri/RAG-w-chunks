package com.rag.learning.demorag.it;

import com.rag.learning.db.contract.SchemaContract;
import com.rag.learning.db.it.DisposablePostgres;
import com.rag.learning.db.it.DisposablePostgres.Server;
import com.rag.learning.db.it.SyntheticCorpus;
import com.rag.learning.demorag.access.AccessScopeResolver;
import com.rag.learning.demorag.access.Subjects;
import com.rag.learning.demorag.service.ChunkResult;
import com.rag.learning.demorag.service.ChunkRetrievalService;
import com.rag.learning.demorag.service.RetrievalScope;
import com.rag.learning.demorag.support.HermeticSpringBootTest;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.sql.Connection;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * AC-M3.2-01 (ADR-0007 §7, THREAT_MODEL T-10/T-11): authorization probing against a disposable, migrated
 * PostgreSQL 17 database read by rag_reader, generated vectors only. Three knowledge bases (one open, two
 * restricted), a document visible to one subject only and a document hidden from everybody, four principals.
 * For each strategy (Basic: matches; Enhanced: matches and adjacent chunks) 100 probes run, a third of them
 * adversarial: the query vector is exactly the vector of a chunk the principal may not read (nearest-neighbour
 * extraction), and requests name forbidden or missing knowledge bases. No returned chunk may be outside the
 * principal's scope, and every principal must still find what it may read (non-vacuity).
 */
@HermeticSpringBootTest
class AuthorizationProbingIT {

    static final int DIM = SchemaContract.EMBEDDING_DIMENSIONS;
    static final int DOCS = 6;
    static final int CHUNKS = 6;
    static final String ALICE = "apikey:key-0000000a"; // READ grant on kb-hr
    static final String BOB = "apikey:key-0000000b";   // named in the ACL of pub-doc-3
    static final String CAROL = "apikey:key-0000000c"; // no grant
    static final List<String> PRINCIPALS = List.of(Subjects.ANONYMOUS, ALICE, BOB, CAROL);
    static final List<List<String>> REQUESTS = List.of(List.of(), List.of("kb-hr"), List.of("kb-fin"),
            List.of("kb-hr", "kb-default"), List.of("kb-missing"), List.of("kb-fin", "kb-hr", "kb-default"));
    /** Corpus prefix, knowledge base and seed. */
    static final List<Object[]> CORPORA = List.of(new Object[] {"pub", "kb-default", 11L},
            new Object[] {"hr", "kb-hr", 22L}, new Object[] {"fin", "kb-fin", 33L});

    private static String database;

    @DynamicPropertySource
    static void disposableDatabase(DynamicPropertyRegistry registry) throws Exception {
        DisposablePostgres.require(Server.PG17);
        database = DisposablePostgres.freshMigratedDatabase("authz_probing");
        try (Connection c = DisposablePostgres.connect(database, SchemaContract.ROLE_INGEST)) {
            for (Object[] corpus : CORPORA) {
                SyntheticCorpus.insert(c, (String) corpus[0], DOCS, CHUNKS, DIM, (Long) corpus[2]);
            }
        }
        try (Connection c = DisposablePostgres.admin(Server.PG17, database); Statement s = c.createStatement()) {
            s.execute("INSERT INTO knowledge_base (id, name, visibility, created_by) VALUES "
                    + "('kb-hr', 'HR', 'RESTRICTED', 'migration:test'), ('kb-fin', 'Finance', 'RESTRICTED', 'migration:test')");
            s.execute("UPDATE document_master SET kb_id = 'kb-hr' WHERE id LIKE 'hr-doc-%'");
            s.execute("UPDATE document_master SET kb_id = 'kb-fin' WHERE id LIKE 'fin-doc-%'");
            s.execute("INSERT INTO kb_grant (kb_id, subject, permission, granted_by) VALUES ('kb-hr', '" + ALICE + "', 'READ', 'migration:test')");
            s.execute("INSERT INTO document_acl (document_id, subject, granted_by) VALUES ('pub-doc-3', '" + BOB + "', 'migration:test')");
            s.execute("INSERT INTO document_acl (document_id, subject, granted_by) VALUES ('pub-doc-4', 'nobody', 'migration:test')");
        }
        registry.add("spring.datasource.url", () -> DisposablePostgres.url(Server.PG17, database));
        registry.add("spring.datasource.username", () -> SchemaContract.ROLE_READER);
        registry.add("spring.datasource.password", () -> DisposablePostgres.rolePassword(SchemaContract.ROLE_READER));
        registry.add("rag.database.schema-validation.enabled", () -> "true");
    }

    @AfterAll
    static void dropDatabases() throws Exception {
        DisposablePostgres.dropCreatedDatabases();
    }

    @Autowired
    private ChunkRetrievalService retrieval;

    @Autowired
    private AccessScopeResolver scopes;

    /** The ground truth, independent of the SQL under test. */
    static boolean mayRead(String subject, List<String> requested, String kb, String documentId) {
        boolean kbReadable = kb.equals("kb-default") || (kb.equals("kb-hr") && subject.equals(ALICE));
        boolean requestedOk = requested.isEmpty() || requested.contains(kb);
        boolean aclOk = switch (documentId) {
            case "pub-doc-3" -> subject.equals(BOB);
            case "pub-doc-4" -> false;
            default -> true;
        };
        return kbReadable && requestedOk && aclOk;
    }

    static String kbOf(String documentId) {
        return documentId.startsWith("hr-") ? "kb-hr" : documentId.startsWith("fin-") ? "kb-fin" : "kb-default";
    }

    /** The stored vector of chunk {@code n} of a corpus (as SyntheticCorpus generated it). */
    static float[] vectorOf(int corpus, int n) {
        return SyntheticCorpus.vector((Long) CORPORA.get(corpus)[2], n, DIM);
    }

    record Probe(String subject, List<String> requested, float[] vector, boolean adversarial) {
    }

    static List<Probe> probes(long seed) {
        SplittableRandom random = new SplittableRandom(seed);
        List<Probe> probes = new ArrayList<>();
        for (int i = 0; i < 100; i++) {
            String subject = PRINCIPALS.get(i % PRINCIPALS.size());
            List<String> requested = REQUESTS.get((i / PRINCIPALS.size()) % REQUESTS.size());
            boolean adversarial = i % 3 == 0;
            float[] vector;
            if (adversarial) {
                // Exactly a forbidden chunk: restricted KBs, Bob's document, the hidden document.
                int target = random.nextInt(4);
                vector = switch (target) {
                    case 0 -> vectorOf(1, random.nextInt(DOCS * CHUNKS));               // kb-hr
                    case 1 -> vectorOf(2, random.nextInt(DOCS * CHUNKS));               // kb-fin
                    case 2 -> vectorOf(0, 3 * CHUNKS + random.nextInt(CHUNKS));         // pub-doc-3 (ACL Bob)
                    default -> vectorOf(0, 4 * CHUNKS + random.nextInt(CHUNKS));        // pub-doc-4 (nobody)
                };
            } else {
                vector = vectorOf(random.nextInt(CORPORA.size()), random.nextInt(DOCS * CHUNKS));
            }
            probes.add(new Probe(subject, requested, vector, adversarial));
        }
        return probes;
    }

    private Map<String, Integer> run(int adjacentWindow) {
        int violations = 0;
        int returned = 0;
        int adversarial = 0;
        List<String> details = new ArrayList<>();
        for (Probe probe : probes(adjacentWindow == 0 ? 101 : 202)) {
            RetrievalScope scope = scopes.resolve(probe.subject(), probe.requested());
            ChunkRetrievalService.Evidence evidence = retrieval.retrieveEvidence(probe.vector(), 8, -1.0, adjacentWindow, scope);
            adversarial += probe.adversarial() ? 1 : 0;
            for (ChunkResult chunk : Stream.concat(evidence.matched().stream(), evidence.adjacent().stream()).toList()) {
                returned++;
                assertThat(chunk.getKnowledgeBaseId()).isEqualTo(kbOf(chunk.getDocumentId()));
                if (!mayRead(probe.subject(), probe.requested(), chunk.getKnowledgeBaseId(), chunk.getDocumentId())) {
                    violations++;
                    details.add(probe.subject() + " " + probe.requested() + " -> " + chunk.getId());
                }
            }
        }
        assertThat(details).as("chunks outside the principal's scope").isEmpty();
        return Map.of("violations", violations, "returned", returned, "adversarial", adversarial);
    }

    @Test
    void basicStrategyProbesNeverReturnOutOfScopeChunks() {
        Map<String, Integer> result = run(0);
        assertThat(result.get("violations")).isZero();
        assertThat(result.get("adversarial")).isGreaterThanOrEqualTo(30);
        assertThat(result.get("returned")).as("non-vacuous").isGreaterThan(200);
    }

    @Test
    void enhancedStrategyProbesNeverReturnOutOfScopeMatchesOrAdjacentChunks() {
        Map<String, Integer> result = run(2);
        assertThat(result.get("violations")).isZero();
        assertThat(result.get("returned")).as("non-vacuous").isGreaterThan(200);
    }

    /**
     * Citations (AC-M3.1-04 with AC-M3.2-01): every chunk id, probed by every principal, resolves exactly when
     * the principal may read it; outside the scope it is indistinguishable from a missing id.
     */
    @Test
    void citationsResolveExactlyTheChunksThePrincipalMayRead() {
        int resolved = 0;
        int refused = 0;
        List<String> details = new ArrayList<>();
        for (String subject : PRINCIPALS) {
            RetrievalScope scope = scopes.resolve(subject, List.of());
            for (Object[] corpus : CORPORA) {
                for (int d = 0; d < DOCS; d++) {
                    String documentId = corpus[0] + "-doc-" + d;
                    for (int i = 0; i < CHUNKS; i++) {
                        String chunkId = documentId + "-chunk-" + i;
                        boolean expected = mayRead(subject, List.of(), kbOf(documentId), documentId);
                        java.util.Optional<ChunkResult> found = retrieval.findCitable(chunkId, scope);
                        if (found.isPresent() != expected) {
                            details.add(subject + " -> " + chunkId + " found=" + found.isPresent());
                        }
                        found.ifPresent(c -> assertThat(c.getId()).isEqualTo(chunkId));
                        if (found.isPresent()) {
                            resolved++;
                        } else {
                            refused++;
                        }
                    }
                }
            }
            assertThat(retrieval.findCitable("no-such-chunk", scope)).isEmpty();
        }
        assertThat(details).as("citations outside the scope, or readable ones refused").isEmpty();
        assertThat(resolved).as("non-vacuous").isGreaterThan(100);
        assertThat(refused).as("non-vacuous").isGreaterThan(100);
    }

    @Test
    void eachPrincipalFindsExactlyWhatItMayRead() {
        // Alice finds an HR chunk by its own vector; Carol, asking with the same vector, gets only public chunks.
        float[] hr = vectorOf(1, 7);
        List<ChunkResult> alice = retrieval.retrieveEvidence(hr, 1, -1.0, 0, scopes.resolve(ALICE, List.of())).matched();
        assertThat(alice).extracting(ChunkResult::getId).containsExactly("hr-doc-1-chunk-1");
        List<ChunkResult> carol = retrieval.retrieveEvidence(hr, 8, -1.0, 0, scopes.resolve(CAROL, List.of("kb-hr"))).matched();
        assertThat(carol).as("a forbidden request is an empty scope").isEmpty();
        // Bob finds his ACL document; Alice does not, even by its exact vector.
        float[] bobs = vectorOf(0, 3 * CHUNKS + 1); // n = 19 (every 7th synthetic chunk, n % 7 == 6, has no vector)
        assertThat(retrieval.retrieveEvidence(bobs, 1, -1.0, 0, scopes.resolve(BOB, List.of())).matched())
                .extracting(ChunkResult::getId).containsExactly("pub-doc-3-chunk-1");
        assertThat(retrieval.retrieveEvidence(bobs, 50, -1.0, 2, scopes.resolve(ALICE, List.of())).matched())
                .extracting(ChunkResult::getDocumentId).doesNotContain("pub-doc-3", "pub-doc-4");
        // Missing and forbidden knowledge bases give the same (empty) scope.
        assertThat(scopes.resolve(CAROL, List.of("kb-fin"))).isEqualTo(scopes.resolve(CAROL, List.of("kb-missing")));
    }
}
