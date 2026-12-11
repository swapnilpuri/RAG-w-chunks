package com.learning.rag.isolation;

import com.learning.rag.ingestion.IngestionFailedException;
import com.learning.rag.ingestion.IngestionFailureClass;
import com.learning.rag.ingestion.IngestionOwnership;
import com.learning.rag.ingestion.IngestionRecovery;
import com.learning.rag.service.EmbeddingService;
import com.learning.rag.service.IngestionService;
import com.learning.rag.service.StreamingIngestionService;
import com.learning.rag.support.HermeticSpringBootTest;
import com.learning.rag.support.RefusingIngestionOwnership;
import com.zaxxer.hikari.HikariDataSource;
import org.apache.camel.Exchange;
import org.apache.camel.ProducerTemplate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;

import javax.sql.DataSource;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * REV-B2B-03-R1: in a hermetic context (no database) the ingestion ownership is the refusing test double,
 * and every callable ingestion entry point fails closed with {@code OWNERSHIP_LOST}: the service APIs and the
 * ingestion route. Nothing is written, no connection is opened and the provider is never called.
 */
@HermeticSpringBootTest
class HermeticIngestionOwnershipTest {

    @Autowired
    private IngestionOwnership ownership;

    @Autowired
    private ObjectProvider<IngestionRecovery> recovery;

    @Autowired
    private StreamingIngestionService streamingIngestionService;

    @Autowired
    private IngestionService ingestionService;

    @Autowired
    private ProducerTemplate producer;

    @Autowired
    private EmbeddingService embeddingService;

    @Autowired
    private DataSource dataSource;

    @TempDir
    Path dir;

    @Test
    void theHermeticContextHasTheRefusingOwnershipAndNoRecovery() {
        assertThat(ownership).isInstanceOf(RefusingIngestionOwnership.class);
        assertThat(ownership.owned()).isFalse();
        assertThat(recovery.getIfAvailable()).isNull();
    }

    @Test
    void everyCallableEntryPointFailsClosedWithoutOwnership() throws Exception {
        File file = Files.writeString(dir.resolve("entry.md"), "text that must not be ingested").toFile();

        for (Runnable entry : new Runnable[] {
                () -> streamingIngestionService.ingestDocumentStreaming(file, "entry.md", "md"),
                () -> ingestionService.ingestDocument(file, "entry.md", "md")}) {
            assertThatThrownBy(entry::run).isInstanceOfSatisfying(IngestionFailedException.class, e -> {
                assertThat(e.failureClass()).isEqualTo(IngestionFailureClass.OWNERSHIP_LOST);
                assertThat(e.jobId()).isNull();
            });
        }

        Exchange routed = producer.request("direct:ingest-document", exchange -> {
            exchange.getIn().setBody(file);
            exchange.getIn().setHeader("filename", "entry.md");
            exchange.getIn().setHeader("fileType", "md");
            exchange.getIn().setHeader(Exchange.FILE_NAME_ONLY, "entry.md");
        });
        assertThat(routed.getMessage().getHeader("ingestionStatus")).isEqualTo("FAILED");
        assertThat(routed.getMessage().getHeader("ingestionFailureClass")).isEqualTo("OWNERSHIP_LOST");

        verifyNoInteractions(embeddingService);
        assertThat(((HikariDataSource) dataSource).getHikariPoolMXBean()).as("no connection was attempted").isNull();
    }
}
