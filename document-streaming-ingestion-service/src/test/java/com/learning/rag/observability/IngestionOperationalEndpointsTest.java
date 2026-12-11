package com.learning.rag.observability;

import com.learning.rag.ingestion.IngestionFailedException;
import com.learning.rag.ingestion.IngestionFailureClass;
import com.learning.rag.ingestion.IngestionPipeline;
import com.learning.rag.ingestion.IngestionResult;
import com.learning.rag.service.StreamingIngestionService;
import com.learning.rag.support.HermeticSpringBootTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.io.File;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * AC-M1.4-08 (ARCH-004a) for the ingestion service: liveness is UP independently of the database; readiness is
 * DOWN within 10 s while the database is unreachable (the hermetic datasource can never connect); the service's
 * unit of work is a file, so its request, error and latency metrics are {@code rag_ingestion_files} (by outcome
 * and reason code) and {@code rag_ingestion_duration} (with percentile histogram buckets), exported at
 * /actuator/prometheus. The listener is bound to 127.0.0.1 by default (application.properties). The
 * database-up readiness case is covered by the DB integration lane.
 */
@HermeticSpringBootTest
@AutoConfigureMockMvc
// The readiness probe really connects. An IP-literal loopback port that refuses connections keeps the
// database unreachable without a name lookup, so the hermetic egress guard stays strict (no allow-list entry).
@TestPropertySource(properties = "spring.datasource.url=jdbc:postgresql://127.0.0.1:1/hermetic_no_database")
class IngestionOperationalEndpointsTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    StreamingIngestionService service;

    @MockitoBean
    IngestionPipeline pipeline;

    @Test
    void livenessIsUpAndReadinessIsDownWhileTheDatabaseIsUnreachable() throws Exception {
        mvc.perform(get("/actuator/health/liveness")).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("UP"));
        long start = System.nanoTime();
        mvc.perform(get("/actuator/health/readiness"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.status").value("DOWN"))
                .andExpect(jsonPath("$.components").doesNotExist());
        assertThat((System.nanoTime() - start) / 1_000_000).as("readiness answers DOWN within 10 s").isLessThan(10_000);
    }

    @Test
    void fileCountErrorAndLatencyMetricsAreExported() throws Exception {
        when(pipeline.ingest(any(File.class), eq("ok.md"), anyString(), anyString()))
                .thenReturn(new IngestionResult("job-1", IngestionResult.Status.SUCCEEDED, "doc-1", 2, "h"));
        when(pipeline.ingest(any(File.class), eq("bomb.docx"), anyString(), anyString()))
                .thenThrow(new IngestionFailedException("job-2", IngestionFailureClass.DECOMPRESSION_LIMIT_EXCEEDED,
                        "refused", null));
        service.ingestDocumentStreaming(new File("ok.md"), "ok.md", "md");
        assertThatThrownBy(() -> service.ingestDocumentStreaming(new File("bomb.docx"), "bomb.docx", "docx"))
                .isInstanceOf(IngestionFailedException.class);

        String metrics = mvc.perform(get("/actuator/prometheus")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(metrics)
                .containsPattern("rag_ingestion_files_total\\{[^}]*failure_class=\"none\"[^}]*outcome=\"succeeded\"[^}]*\\} 1")
                .containsPattern("rag_ingestion_files_total\\{[^}]*failure_class=\"DECOMPRESSION_LIMIT_EXCEEDED\"[^}]*outcome=\"failed\"[^}]*\\} 1")
                .containsPattern("rag_ingestion_duration_seconds_bucket\\{[^}]*outcome=\"succeeded\"")
                .contains("rag_ingestion_duration_seconds_count")
                .contains("jvm_memory_used_bytes");
    }
}
