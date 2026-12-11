package com.learning.rag.ingestion;

import com.learning.rag.processor.StreamingDocumentProcessor;
import com.learning.rag.service.CanonicalText;
import com.learning.rag.service.StreamingChunkingService;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.json.JsonMapper;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit tests of {@link IngestionPipeline} (Batch 2B: HD-05 identity, DEF-008 staging and cleanup, DEF-010
 * no extractable text, DEF-012 failure classes) with an in-memory store and a fake embedder. Database
 * behaviour of the same rules is covered by IngestionDatabaseIT.
 */
class IngestionPipelineTest {

    static final int DIM = 3072;

    @TempDir
    Path dir;

    final InMemoryIngestionStore store = new InMemoryIngestionStore();
    final AtomicInteger embedCalls = new AtomicInteger();
    TextEmbedder embedder = text -> {
        embedCalls.incrementAndGet();
        return unit(text);
    };

    static float[] unit(String text) {
        float[] v = new float[DIM];
        v[Math.floorMod(text.hashCode(), DIM)] = 1f;
        return v;
    }

    IngestionPipeline pipeline() {
        return new IngestionPipeline(store, new StreamingDocumentProcessor(), new StreamingChunkingService(),
                t -> embedder.embed(t), new JsonMapper(), 3);
    }

    Path write(String name, String text) throws IOException {
        return Files.writeString(dir.resolve(name), text, StandardCharsets.UTF_8);
    }

    static String text(int paragraphs, String tag) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < paragraphs; i++) {
            sb.append("Paragraph ").append(i).append(" of ").append(tag)
                    .append(": synthetic text about streaming ingestion and exact overlap.\n\n");
        }
        return sb.toString();
    }

    IngestionFailedException failure(Path file, String type) {
        try {
            pipeline().ingest(file.toFile(), file.getFileName().toString(), type, "corr");
        } catch (IngestionFailedException e) {
            return e;
        }
        throw new AssertionError("expected an ingestion failure");
    }

    @Test
    void ingestsPublishesAndRecordsTheCanonicalContentHash() throws Exception {
        String content = "\uFEFF" + text(40, "alpha").replace("\n", "\r\n");
        Path file = write("alpha.md", content);

        IngestionResult result = pipeline().ingest(file.toFile(), "alpha.md", "md", "corr-1");

        assertThat(result.status()).isEqualTo(IngestionResult.Status.SUCCEEDED);
        String canonical = CanonicalText.of(content);
        assertThat(canonical).doesNotContain("\uFEFF", "\r");
        assertThat(result.contentHash()).isEqualTo(HexFormat.of().formatHex(
                MessageDigest.getInstance("SHA-256").digest(canonical.getBytes(StandardCharsets.UTF_8))));
        InMemoryIngestionStore.Doc doc = store.documents.get(result.documentId());
        assertThat(doc.status()).isEqualTo("READY");
        assertThat(doc.totalChunks()).isEqualTo(result.chunkCount()).isEqualTo(store.chunks.get(doc.id()).size());
        assertThat(embedCalls.get()).isEqualTo(result.chunkCount());
        // Chunk texts reconstruct the canonical text exactly.
        StringBuilder rebuilt = new StringBuilder();
        String previous = null;
        for (IngestionStore.ChunkRow row : store.chunks.get(doc.id())) {
            if (previous == null) {
                rebuilt.append(row.content());
            } else {
                int overlap = new StreamingChunkingService().chunkOverlap();
                assertThat(row.content()).startsWith(previous.substring(previous.length() - overlap));
                rebuilt.append(row.content().substring(overlap));
            }
            previous = row.content();
        }
        assertThat(rebuilt.toString()).isEqualTo(canonical);
        assertThat(store.jobs.get(result.jobId()).status()).isEqualTo("SUCCEEDED");
    }

    @Test
    void identicalContentUnderAnyFilenameIsSkippedWithZeroProviderCalls() throws Exception {
        String content = text(30, "beta");
        IngestionResult first = pipeline().ingest(write("beta.md", content).toFile(), "beta.md", "md", "c1");
        int callsAfterFirst = embedCalls.get();

        // Same canonical content: different name, different line endings, BOM, surrounding whitespace.
        Path renamed = write("beta-copy.txt", "\uFEFF\n\n  " + content.replace("\n", "\r\n") + "\n  \n");
        IngestionResult second = pipeline().ingest(renamed.toFile(), "beta-copy.txt", "txt", "c2");

        assertThat(second.status()).isEqualTo(IngestionResult.Status.SKIPPED_DUPLICATE);
        assertThat(second.documentId()).isEqualTo(first.documentId());
        assertThat(second.contentHash()).isEqualTo(first.contentHash());
        assertThat(embedCalls.get()).as("provider calls for the duplicate").isEqualTo(callsAfterFirst);
        assertThat(store.documents).hasSize(1);
        assertThat(store.jobs.get(second.jobId()).status()).isEqualTo("SKIPPED_DUPLICATE");
    }

    @Test
    void changedContentUnderAReusedFilenameIsASeparateDocument() throws Exception {
        IngestionResult v1 = pipeline().ingest(write("policy.md", text(20, "v1")).toFile(), "policy.md", "md", "c1");
        IngestionResult v2 = pipeline().ingest(write("policy.md", text(20, "v2")).toFile(), "policy.md", "md", "c2");

        assertThat(v2.status()).isEqualTo(IngestionResult.Status.SUCCEEDED);
        assertThat(v2.documentId()).isNotEqualTo(v1.documentId());
        assertThat(v2.contentHash()).isNotEqualTo(v1.contentHash());
        assertThat(store.documents.values()).extracting(InMemoryIngestionStore.Doc::filename)
                .containsExactly("policy.md", "policy.md");
    }

    @Test
    void emptyAndWhitespaceOnlyFilesHaveNoExtractableTextAndCreateNoDocument() throws Exception {
        for (String content : List.of("", "   \n\t\r\n  ", "\uFEFF", "\uFEFF \u0000 \n")) {
            IngestionFailedException e = failure(write("blank.txt", content), "txt");
            assertThat(e.failureClass()).isEqualTo(IngestionFailureClass.NO_EXTRACTABLE_TEXT);
            assertThat(e.retryable()).isFalse();
            assertThat(store.jobs.get(e.jobId()).status()).isEqualTo("FAILED");
        }
        assertThat(store.documents).isEmpty();
        assertThat(embedCalls.get()).isZero();
    }

    @Test
    void imageOnlyPdfAndEmptyDocxAndXlsxHaveNoExtractableText() throws Exception {
        Path pdf = dir.resolve("scan.pdf");
        try (PDDocument doc = new PDDocument()) {
            PDPage page = new PDPage();
            doc.addPage(page);
            BufferedImage image = new BufferedImage(40, 40, BufferedImage.TYPE_INT_RGB);
            image.setRGB(5, 5, 0xFFFFFF);
            PDImageXObject xobject = LosslessFactory.createFromImage(doc, image);
            try (PDPageContentStream content = new PDPageContentStream(doc, page)) {
                content.drawImage(xobject, 50, 50);
            }
            doc.save(pdf.toFile());
        }
        Path docx = com.learning.rag.support.OoxmlFixtures.docx(dir.resolve("empty.docx"), null);
        assertThat(failure(pdf, "pdf").failureClass()).isEqualTo(IngestionFailureClass.NO_EXTRACTABLE_TEXT);
        assertThat(failure(docx, "docx").failureClass()).isEqualTo(IngestionFailureClass.NO_EXTRACTABLE_TEXT);
        assertThat(store.documents).isEmpty();
        assertThat(embedCalls.get()).isZero();

        // An XLSX always yields its sheet headers, so an empty workbook is ingested as that text (not image-only).
        Path xlsx = com.learning.rag.support.OoxmlFixtures.xlsx(dir.resolve("empty.xlsx"), "Only", null);
        assertThat(pipeline().ingest(xlsx.toFile(), "empty.xlsx", "xlsx", "c").status())
                .isEqualTo(IngestionResult.Status.SUCCEEDED);
    }

    @Test
    void unsupportedAndCorruptFilesAreClassified() throws Exception {
        assertThat(failure(write("data.csv", "a,b"), "csv").failureClass()).isEqualTo(IngestionFailureClass.UNSUPPORTED_FILE_TYPE);
        assertThat(failure(write("broken.docx", "not a zip"), "docx").failureClass()).isEqualTo(IngestionFailureClass.EXTRACTION_FAILED);
        assertThat(failure(write("broken.xlsx", "not a zip"), "xlsx").failureClass()).isEqualTo(IngestionFailureClass.EXTRACTION_FAILED);
        assertThat(failure(write("broken.pdf", "not a pdf"), "pdf").failureClass()).isEqualTo(IngestionFailureClass.EXTRACTION_FAILED);
        assertThat(store.documents).isEmpty();
    }

    @Test
    void anEmbeddingFailureDiscardsTheStagedDocumentAndIsRetryable() throws Exception {
        Path file = write("gamma.md", text(60, "gamma"));
        embedder = text -> {
            if (embedCalls.incrementAndGet() == 5) {
                throw new IOException("synthetic provider outage");
            }
            return unit(text);
        };
        IngestionFailedException e = failure(file, "md");
        assertThat(e.failureClass()).isEqualTo(IngestionFailureClass.EMBEDDING_FAILURE);
        assertThat(e.retryable()).isTrue();
        assertThat(store.documents).as("staged document and its written batch are removed").isEmpty();
        assertThat(store.chunks).isEmpty();
        assertThat(store.jobs.get(e.jobId()).message()).doesNotContain("synthetic provider outage");

        // The retry is idempotent: one READY document, attempt 2.
        embedder = text -> {
            embedCalls.incrementAndGet();
            return unit(text);
        };
        IngestionResult retry = pipeline().ingest(file.toFile(), "gamma.md", "md", "c2");
        assertThat(retry.status()).isEqualTo(IngestionResult.Status.SUCCEEDED);
        assertThat(store.documents).hasSize(1);
        assertThat(store.jobs.get(retry.jobId()).attempt()).isEqualTo(2);
        IngestionResult again = pipeline().ingest(file.toFile(), "gamma.md", "md", "c3");
        assertThat(again.status()).isEqualTo(IngestionResult.Status.SKIPPED_DUPLICATE);
    }

    @Test
    void invalidVectorsAreRejectedBeforePersistenceAndNeverRescaled() throws Exception {
        for (float[] bad : List.of(new float[768], scaled(2f), nan())) {
            embedder = text -> bad;
            IngestionFailedException e = failure(write("delta.md", text(10, "delta")), "md");
            assertThat(e.failureClass()).isEqualTo(IngestionFailureClass.EMBEDDING_INVALID);
            assertThat(e.retryable()).isFalse();
        }
        assertThat(store.documents).isEmpty();
    }

    @Test
    void aDatabaseFailureWhileWritingIsClassifiedAndCleanedUp() throws Exception {
        store.beforeInsert = id -> {
            throw new org.springframework.dao.DataAccessResourceFailureException("synthetic connection loss");
        };
        IngestionFailedException e = failure(write("eps.md", text(10, "eps")), "md");
        assertThat(e.failureClass()).isEqualTo(IngestionFailureClass.DATABASE_FAILURE);
        assertThat(e.retryable()).isTrue();
        assertThat(store.documents).isEmpty();
    }

    @Test
    void identicalContentStagedByAnotherJobIsARetryableDuplicateInProgress() throws Exception {
        String content = text(5, "zeta");
        String hash = CanonicalText.digest(new java.io.StringReader(content)).sha256();
        store.createPendingDocument("other.md", "md", hash, "{}");
        IngestionFailedException e = failure(write("zeta.md", content), "md");
        assertThat(e.failureClass()).isEqualTo(IngestionFailureClass.DUPLICATE_IN_PROGRESS);
        assertThat(e.retryable()).isTrue();
        assertThat(embedCalls.get()).isZero();
        assertThat(store.documents).hasSize(1).allSatisfy((id, d) -> assertThat(d.filename()).isEqualTo("other.md"));
    }

    @Test
    void recoveryRemovesStagedDocumentsAndInterruptsRunningJobs() {
        store.startJob("c", "x.md", "md");
        store.createPendingDocument("x.md", "md", "a".repeat(64), "{}");
        assertThat(store.recoverInterrupted()).containsExactly(1, 1);
        assertThat(store.documents).isEmpty();
        assertThat(store.jobs.values()).allSatisfy(j ->
                assertThat(j.failureClass()).isEqualTo(IngestionFailureClass.INTERRUPTED));
        assertThat(IngestionFailureClass.INTERRUPTED.retryable()).isTrue();
    }

    @Test
    void anUnrecordableJobIsADatabaseFailureWithoutJobId() {
        IngestionStore down = new InMemoryIngestionStore() {
            @Override
            public synchronized String startJob(String correlationId, String filename, String fileType) {
                throw new org.springframework.dao.DataAccessResourceFailureException("down");
            }
        };
        IngestionPipeline p = new IngestionPipeline(down, new StreamingDocumentProcessor(), new StreamingChunkingService(),
                embedder, new JsonMapper(), 3);
        assertThatThrownBy(() -> p.ingest(dir.resolve("x.md").toFile(), "x.md", "md", "c"))
                .isInstanceOfSatisfying(IngestionFailedException.class, e -> {
                    assertThat(e.jobId()).isNull();
                    assertThat(e.failureClass()).isEqualTo(IngestionFailureClass.DATABASE_FAILURE);
                });
    }

    // ------------------------------------------------------------------ REV-B2B-03-R1: ownership fails closed

    @Test
    void withoutOwnershipNothingIsWrittenAndTheProviderIsNeverCalled() throws Exception {
        store.owned = false;
        Path file = write("unowned.md", text(20, "unowned"));

        assertThatThrownBy(() -> pipeline().ingest(file.toFile(), "unowned.md", "md", "c"))
                .isInstanceOfSatisfying(IngestionFailedException.class, e -> {
                    assertThat(e.failureClass()).isEqualTo(IngestionFailureClass.OWNERSHIP_LOST);
                    assertThat(e.retryable()).isTrue();
                    assertThat(e.jobId()).isNull();
                });
        assertThat(embedCalls.get()).as("no provider call without ownership").isZero();
        assertThat(store.jobs).isEmpty();
        assertThat(store.documents).isEmpty();
    }

    @Test
    void ownershipLostDuringARunStopsProviderCallsBeforeTheNextBatchAndNothingIsPublished() throws Exception {
        Path file = write("lost.md", text(40, "lost"));
        TextEmbedder counting = embedder;
        embedder = t -> {
            float[] v = counting.embed(t);
            if (embedCalls.get() == 3) {
                store.owned = false; // the ownership session is lost while the first batch (3 chunks) is embedded
            }
            return v;
        };

        IngestionFailedException e = failure(file, "md");

        assertThat(e.failureClass()).isEqualTo(IngestionFailureClass.OWNERSHIP_LOST);
        assertThat(embedCalls.get()).as("only the batch that was already being embedded").isEqualTo(3);
        assertThat(store.publishCalls).isZero();
        assertThat(store.documents.values()).noneMatch(d -> "READY".equals(d.status()));
    }

    @Test
    void batchSizeMustBePositive() {
        assertThatThrownBy(() -> new IngestionPipeline(store, new StreamingDocumentProcessor(),
                new StreamingChunkingService(), embedder, new JsonMapper(), 0))
                .isInstanceOf(IllegalArgumentException.class);
    }

    // ------------------------------------------------------------------ REV-B2B-02: pass 1 / pass 2 consistency

    /** A processor whose extracted text is different on the second (chunking) pass. */
    static final class ChangingProcessor extends StreamingDocumentProcessor {
        private final String first;
        private final String second;
        final AtomicInteger reads = new AtomicInteger();

        ChangingProcessor(String first, String second) {
            this.first = first;
            this.second = second;
        }

        @Override
        public java.io.Reader getDocumentReader(java.io.File file, String fileType) {
            return new java.io.StringReader(reads.getAndIncrement() == 0 ? first : second);
        }
    }

    IngestionPipeline pipeline(StreamingDocumentProcessor processor) {
        return new IngestionPipeline(store, processor, new StreamingChunkingService(), t -> embedder.embed(t),
                new JsonMapper(), 3);
    }

    @Test
    void contentThatChangesBetweenTheHashingAndTheChunkingPassIsNeverPublished() throws Exception {
        String hashed = text(30, "stable");
        // Same length, one character different, in the middle of the text: only a full digest can tell.
        char[] changed = hashed.toCharArray();
        changed[changed.length / 2] = changed[changed.length / 2] == 'x' ? 'y' : 'x';
        ChangingProcessor processor = new ChangingProcessor(hashed, new String(changed));
        Path file = write("changing.md", hashed);

        IngestionFailedException e;
        try {
            pipeline(processor).ingest(file.toFile(), "changing.md", "md", "c");
            throw new AssertionError("expected CONTENT_CHANGED");
        } catch (IngestionFailedException f) {
            e = f;
        }

        assertThat(processor.reads.get()).isEqualTo(2);
        assertThat(e.failureClass()).isEqualTo(IngestionFailureClass.CONTENT_CHANGED);
        assertThat(e.retryable()).isTrue();
        assertThat(e.getMessage()).contains("changed between the hashing pass and the chunking pass")
                .contains(CanonicalText.digest(new java.io.StringReader(hashed)).sha256().substring(0, 12))
                .contains(CanonicalText.digest(new java.io.StringReader(new String(changed))).sha256().substring(0, 12));
        assertThat(store.publishCalls).as("publication is never attempted").isZero();
        assertThat(store.documents).as("the staged document and its chunks are removed").isEmpty();
        assertThat(store.chunks).isEmpty();
        assertThat(store.jobs.get(e.jobId()).status()).isEqualTo("FAILED");
        assertThat(store.jobs.get(e.jobId()).failureClass()).isEqualTo(IngestionFailureClass.CONTENT_CHANGED);

        // A retry with stable content succeeds; a further copy is a duplicate with zero provider calls.
        IngestionResult retry = pipeline().ingest(file.toFile(), "changing.md", "md", "c2");
        assertThat(retry.status()).isEqualTo(IngestionResult.Status.SUCCEEDED);
        int calls = embedCalls.get();
        assertThat(pipeline().ingest(write("copy.md", hashed).toFile(), "copy.md", "md", "c3").status())
                .isEqualTo(IngestionResult.Status.SKIPPED_DUPLICATE);
        assertThat(embedCalls.get()).isEqualTo(calls);
    }

    @Test
    void aSecondPassThatIsShorterOrLongerIsAlsoDetected() throws Exception {
        String hashed = text(12, "length");
        for (String second : List.of(hashed.substring(0, hashed.length() / 2), hashed + "\n\nAppended paragraph.")) {
            InMemoryIngestionStore fresh = new InMemoryIngestionStore();
            IngestionPipeline p = new IngestionPipeline(fresh, new ChangingProcessor(hashed, second),
                    new StreamingChunkingService(), embedder, new JsonMapper(), 3);
            assertThatThrownBy(() -> p.ingest(write("len.md", hashed).toFile(), "len.md", "md", "c"))
                    .isInstanceOfSatisfying(IngestionFailedException.class, f ->
                            assertThat(f.failureClass()).isEqualTo(IngestionFailureClass.CONTENT_CHANGED));
            assertThat(fresh.documents).isEmpty();
        }
    }

    @Test
    void theSecondPassDigestEqualsTheFirstForEveryStableInput() throws Exception {
        for (String content : List.of(text(50, "pdf-like"), "\uFEFFA\r\nB\u0000C\uD83D\uDE00 \u00E9 end  ",
                "x".repeat(20_000))) {
            InMemoryIngestionStore fresh = new InMemoryIngestionStore();
            IngestionPipeline p = new IngestionPipeline(fresh, new StreamingDocumentProcessor(),
                    new StreamingChunkingService(), embedder, new JsonMapper(), 3);
            IngestionResult r = p.ingest(write("stable.txt", content).toFile(), "stable.txt", "txt", "c");
            assertThat(r.status()).isEqualTo(IngestionResult.Status.SUCCEEDED);
            assertThat(r.contentHash()).isEqualTo(CanonicalText.digest(new java.io.StringReader(content)).sha256());
        }
    }

    // ------------------------------------------------------------------ REV-B2B-01: atomic publication

    @Test
    void publicationAndJobCompletionAreOneStepAndNoProviderCallHappensDuringIt() throws Exception {
        List<String> order = new java.util.concurrent.CopyOnWriteArrayList<>();
        embedder = text -> {
            order.add("embed");
            return unit(text);
        };
        store.beforePublish = id -> order.add("publish");
        IngestionResult result = pipeline().ingest(write("atomic.md", text(20, "atomic")).toFile(), "atomic.md", "md", "c");

        assertThat(order.getLast()).isEqualTo("publish");
        assertThat(order.indexOf("publish")).as("no provider call after publication began").isEqualTo(order.size() - 1);
        assertThat(store.publishCalls).isEqualTo(1);
        assertThat(store.documents.get(result.documentId()).status()).isEqualTo("READY");
        assertThat(store.jobs.get(result.jobId()).status()).isEqualTo("SUCCEEDED");
        assertThat(store.jobs.get(result.jobId()).documentId()).isEqualTo(result.documentId());
    }

    @Test
    void aFailureDuringPublicationRollsBackLeavesNoReadyDocumentAndIsRetryable() throws Exception {
        Path file = write("pub.md", text(20, "pub"));
        store.midPublish = id -> {
            throw new org.springframework.dao.DataAccessResourceFailureException("synthetic failure mid-publication");
        };
        IngestionFailedException e = failure(file, "md");

        assertThat(e.failureClass()).isEqualTo(IngestionFailureClass.DATABASE_FAILURE);
        assertThat(e.retryable()).isTrue();
        assertThat(store.documents).as("rolled back to PENDING, then discarded").isEmpty();
        assertThat(store.jobs.get(e.jobId()).status()).isEqualTo("FAILED");

        store.midPublish = id -> { };
        IngestionResult retry = pipeline().ingest(file.toFile(), "pub.md", "md", "c2");
        assertThat(retry.status()).isEqualTo(IngestionResult.Status.SUCCEEDED);
        assertThat(store.jobs.get(retry.jobId()).attempt()).isEqualTo(2);
        assertThat(pipeline().ingest(file.toFile(), "pub.md", "md", "c3").status())
                .isEqualTo(IngestionResult.Status.SKIPPED_DUPLICATE);
        assertThat(store.documents.values()).extracting(InMemoryIngestionStore.Doc::status).containsExactly("READY");
    }

    @Test
    void aJobThatIsNoLongerRunningPreventsPublication() throws Exception {
        // For example startup recovery of a successor marked the job FAILED while this run was writing.
        store.beforePublish = id -> store.jobs.replaceAll((k, j) -> new InMemoryIngestionStore.Job(j.id(), j.filename(),
                "FAILED", IngestionFailureClass.INTERRUPTED, j.hash(), null, j.attempt(), "recovered"));
        IngestionFailedException e = failure(write("late.md", text(10, "late")), "md");

        assertThat(e.failureClass()).isEqualTo(IngestionFailureClass.INTERNAL_ERROR);
        assertThat(store.documents).as("no READY document without a SUCCEEDED job").isEmpty();
        assertThat(store.jobs.get(e.jobId()).failureClass()).as("the earlier terminal state is kept")
                .isEqualTo(IngestionFailureClass.INTERRUPTED);
    }

    @Test
    void aCommittedPublicationWhoseCallFailedIsReportedAsSucceeded() throws Exception {
        store.afterCommit = new org.springframework.dao.DataAccessResourceFailureException("connection lost during commit");
        IngestionResult result = pipeline().ingest(write("ambiguous.md", text(10, "ambiguous")).toFile(), "ambiguous.md",
                "md", "c");

        assertThat(result.status()).isEqualTo(IngestionResult.Status.SUCCEEDED);
        assertThat(store.documents.get(result.documentId()).status()).isEqualTo("READY");
        assertThat(store.jobs.get(result.jobId()).status()).isEqualTo("SUCCEEDED");
    }

    @Test
    void aFailureBeforePublicationLeavesNothingAndTheJobIsFailed() throws Exception {
        store.beforePublish = id -> {
            throw new org.springframework.dao.DataAccessResourceFailureException("synthetic failure before publication");
        };
        IngestionFailedException e = failure(write("before.md", text(10, "before")), "md");
        assertThat(e.failureClass()).isEqualTo(IngestionFailureClass.DATABASE_FAILURE);
        assertThat(store.documents).isEmpty();
        assertThat(store.jobs.get(e.jobId()).status()).isEqualTo("FAILED");
    }

    @Test
    void anOwnershipLossIsClassifiedAndRetryable() throws Exception {
        store.beforeInsert = id -> {
            throw new IngestionOwnershipException("the ingestion lock is no longer held by this instance");
        };
        IngestionFailedException e = failure(write("owner.md", text(10, "owner")), "md");
        assertThat(e.failureClass()).isEqualTo(IngestionFailureClass.OWNERSHIP_LOST);
        assertThat(e.retryable()).isTrue();
        assertThat(store.documents).isEmpty();
    }

    private static float[] scaled(float factor) {
        float[] v = new float[DIM];
        v[0] = factor;
        return v;
    }

    private static float[] nan() {
        float[] v = new float[DIM];
        v[0] = Float.NaN;
        return v;
    }
}
