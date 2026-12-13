package com.rag.learning.demorag.it;

import com.rag.learning.core.embedding.SyntheticHashEmbedder;
import com.rag.learning.core.registry.ContentAddressedId;
import com.rag.learning.db.contract.SchemaContract;
import com.rag.learning.db.it.DisposablePostgres;
import com.rag.learning.db.it.DisposablePostgres.Server;
import com.rag.learning.db.it.SyntheticCorpus;
import com.rag.learning.demorag.eval.BaselineQuestion;
import com.rag.learning.demorag.eval.BaselineRunner;
import com.rag.learning.demorag.service.EmbeddingService;
import com.rag.learning.demorag.strategy.BaselineStrategies;
import com.rag.learning.demorag.support.HermeticSpringBootTest;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.google.genai.GoogleGenAiChatModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * BASELINE-0 (ADR-0008; AC-M3.1-01, AC-M3.1-06, TEST-005): runs both built-in strategies over the synthetic
 * corpus and evaluation dataset v1 against a disposable, migrated PostgreSQL 17 database read by rag_reader.
 *
 * <p>Everything is synthetic and offline: the documents and questions are the committed {@code synthetic-data},
 * chunked by a fixed-size fixture chunker (1000 characters, 200 overlap; not the ingestion service's
 * structure-aware chunker), and both chunks and queries are embedded by {@link SyntheticHashEmbedder}, whose
 * profile is registered and stamped on every chunk. The chat model is never touched. Two runs give byte-identical
 * deterministic sections, and the committed {@code docs/milestones/M3.1/BASELINE-0.md} must contain exactly the
 * generated section (regenerate it from {@code target/baseline/BASELINE-0.generated.md} when the inputs change).
 * The cloud-profile refusal is covered by {@code BaselineRunnerRefusalTest}.
 */
@HermeticSpringBootTest
class BaselineRunnerIT {

    static final int DIM = SchemaContract.EMBEDDING_DIMENSIONS;
    static final long EMBEDDER_SEED = 20_260_801L;
    static final long BOOTSTRAP_SEED = 8_008L;
    static final int RESAMPLES = 1000;
    static final int CHUNK_SIZE = 1000;
    static final int CHUNK_OVERLAP = 200;
    static final String BEGIN = "<!-- BEGIN GENERATED: BaselineRunnerIT deterministic section -->";
    static final String END = "<!-- END GENERATED -->";
    static final SyntheticHashEmbedder EMBEDDER = new SyntheticHashEmbedder(DIM, EMBEDDER_SEED);
    static final ContentAddressedId PROFILE = EMBEDDER.profile();
    static final Path REPO = Path.of(System.getProperty("hermetic.module.basedir", "."), "..");

    private static String database;
    private static String corpusFingerprint;

    static String read(Path p) throws Exception {
        return Files.readString(p, StandardCharsets.UTF_8).replace("\r\n", "\n");
    }

    /** [start, end) windows of the fixture chunker. */
    static List<int[]> windows(int length) {
        List<int[]> spans = new ArrayList<>();
        for (int start = 0; start < length; start += CHUNK_SIZE - CHUNK_OVERLAP) {
            int end = Math.min(length, start + CHUNK_SIZE);
            spans.add(new int[] {start, end});
            if (end == length) {
                break;
            }
        }
        return spans;
    }

    @DynamicPropertySource
    static void disposableDatabase(DynamicPropertyRegistry registry) throws Exception {
        DisposablePostgres.require(Server.PG17);
        database = DisposablePostgres.freshMigratedDatabase("baseline");
        Map<String, String> documents = new TreeMap<>();
        try (Stream<Path> files = Files.list(REPO.resolve("synthetic-data/documents"))) {
            for (Path p : files.filter(f -> f.toString().endsWith(".md")).toList()) {
                documents.put(p.getFileName().toString(), read(p));
            }
        }
        StringBuilder fingerprint = new StringBuilder("chunker=fixed-" + CHUNK_SIZE + "-" + CHUNK_OVERLAP + ";profile="
                + PROFILE.id());
        try (Connection c = DisposablePostgres.admin(Server.PG17, database);
             PreparedStatement ps = c.prepareStatement("INSERT INTO rag_config_version (id, kind, name, body, body_sha256, "
                     + "content_key) VALUES (?, ?, ?, ?, ?, ?)")) {
            ps.setString(1, PROFILE.id());
            ps.setString(2, PROFILE.kind().name());
            ps.setString(3, PROFILE.name());
            ps.setString(4, PROFILE.canonicalBody());
            ps.setString(5, PROFILE.bodySha256());
            ps.setLong(6, PROFILE.contentKey());
            ps.executeUpdate();
        }
        try (Connection c = DisposablePostgres.connect(database, SchemaContract.ROLE_INGEST)) {
            int d = 0;
            for (Map.Entry<String, String> doc : documents.entrySet()) {
                String id = "syn-" + d++;
                String canonical = doc.getValue();
                fingerprint.append(';').append(doc.getKey()).append('=').append(ContentAddressedId.sha256(canonical));
                List<int[]> spans = windows(canonical.length());
                try (PreparedStatement ps = c.prepareStatement("INSERT INTO document_master (id, filename, file_type, "
                        + "total_chunks, status) VALUES (?, ?, 'md', ?, 'READY')")) {
                    ps.setString(1, id);
                    ps.setString(2, doc.getKey());
                    ps.setInt(3, spans.size());
                    ps.executeUpdate();
                }
                for (int i = 0; i < spans.size(); i++) {
                    String text = canonical.substring(spans.get(i)[0], spans.get(i)[1]);
                    try (PreparedStatement ps = c.prepareStatement("INSERT INTO document_chunks (id, document_id, "
                            + "chunk_index, content, embedding, embedding_profile_key, source_start, source_end) "
                            + "VALUES (?, ?, ?, ?, ?, ?, ?, ?)")) {
                        ps.setString(1, id + "-" + i);
                        ps.setString(2, id);
                        ps.setInt(3, i);
                        ps.setString(4, text);
                        ps.setObject(5, SyntheticCorpus.pg("vector", EMBEDDER.embed(text)));
                        ps.setLong(6, PROFILE.contentKey());
                        ps.setLong(7, spans.get(i)[0]);
                        ps.setLong(8, spans.get(i)[1]);
                        ps.executeUpdate();
                    }
                }
            }
        }
        corpusFingerprint = ContentAddressedId.sha256(fingerprint.toString());
        registry.add("spring.datasource.url", () -> DisposablePostgres.url(Server.PG17, database));
        registry.add("spring.datasource.username", () -> SchemaContract.ROLE_READER);
        registry.add("spring.datasource.password", () -> DisposablePostgres.rolePassword(SchemaContract.ROLE_READER));
        registry.add("rag.database.schema-validation.enabled", () -> "true");
        // ADR-0009: the doubles stand in for the configured models; doubles cost nothing (not real prices).
        registry.add("rag.pricing.models", () -> "gemini-2.5-flash:0:0,gemini-embedding-001:0:0");
    }

    @AfterAll
    static void dropDatabases() throws Exception {
        DisposablePostgres.dropCreatedDatabases();
    }

    @Autowired
    private BaselineRunner runner;
    @Autowired
    private EmbeddingService embeddingService;
    @Autowired
    private GoogleGenAiChatModel chatModel;

    @BeforeEach
    void models() throws Exception {
        reset(embeddingService, chatModel);
        when(embeddingService.generateEmbedding(anyString())).thenAnswer(inv -> EMBEDDER.embed(inv.getArgument(0)));
    }

    BaselineRunner.Inputs inputs(ContentAddressedId profile) throws Exception {
        String dataset = read(REPO.resolve("synthetic-data/evaluation/questions.jsonl"));
        return new BaselineRunner.Inputs(BaselineQuestion.parse(dataset), "synthetic-data/evaluation/questions.jsonl",
                ContentAddressedId.sha256(dataset), List.of(BaselineStrategies.DENSE, BaselineStrategies.ADJACENT),
                profile, corpusFingerprint, BOOTSTRAP_SEED, RESAMPLES);
    }

    @Test
    void baselineIsReproducibleAndMatchesTheCommittedReport() throws Exception {
        BaselineRunner.Report first = runner.run(inputs(PROFILE));
        BaselineRunner.Report second = runner.run(inputs(PROFILE));
        verifyNoInteractions(chatModel);
        String section = first.deterministicSection();
        assertThat(second.deterministicSection()).as("AC-M3.1-06: identical inputs, identical results").isEqualTo(section);
        assertThat(first.results()).hasSize(2);
        assertThat(section).contains(PROFILE.id(), corpusFingerprint, "(synthetic)", "recall@5", "ndcg@5");

        Path out = Path.of(System.getProperty("hermetic.module.basedir", "."), "target", "baseline");
        Files.createDirectories(out);
        Files.writeString(out.resolve("BASELINE-0.generated.md"), BEGIN + "\n" + section + END + "\n\n"
                + first.latencySection(), StandardCharsets.UTF_8);
        String committed = read(REPO.resolve("docs/milestones/M3.1/BASELINE-0.md"));
        int b = committed.indexOf(BEGIN);
        int e = committed.indexOf(END);
        assertThat(b).as("BASELINE-0.md carries the generated section markers").isNotNegative();
        assertThat(committed.substring(b + BEGIN.length() + 1, e))
                .as("docs/milestones/M3.1/BASELINE-0.md matches target/baseline/BASELINE-0.generated.md").isEqualTo(section);
    }
}
