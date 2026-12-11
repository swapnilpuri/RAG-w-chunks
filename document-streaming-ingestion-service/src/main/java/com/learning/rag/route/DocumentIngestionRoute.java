package com.learning.rag.route;

import com.learning.rag.ingestion.IngestionFailedException;
import com.learning.rag.ingestion.IngestionInstanceLock;
import com.learning.rag.ingestion.IngestionRecovery;
import com.learning.rag.ingestion.IngestionResult;
import com.learning.rag.service.StreamingIngestionService;
import lombok.extern.slf4j.Slf4j;
import org.apache.camel.Exchange;
import org.apache.camel.LoggingLevel;
import org.apache.camel.builder.RouteBuilder;
import org.slf4j.MDC;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.File;
import java.util.UUID;

/**
 * File ingestion routes (Batch 2B, DEF-011, AC-M1.2-05).
 *
 * <p>Lifecycle of an input file: the consumer pre-moves it to {@code <input>/inprogress/} while it is
 * processed, and on completion Camel <em>moves</em> it (no copy) to exactly one place:
 * {@code <archive>/<name>} when it was ingested or skipped as a duplicate, {@code <failure>/<name>} when
 * ingestion failed. If that name is taken, a numbered name ({@code name-1.ext}, ...) is used, so an earlier
 * archived or failed file is never overwritten. Nothing is left in the input folder, in
 * {@code inprogress} or in a {@code .camel} folder. If the routing itself fails (the exchange is not
 * handled), the consumer's {@code moveFailed} still moves the file to the failure folder.
 *
 * <p>Route ids are unchanged. The input folder must be writable only by the operator account (DOCX and
 * XLSX are parsed and must come from trusted sources; there is no upload endpoint).
 */
@Component
@Slf4j
public class DocumentIngestionRoute extends RouteBuilder {

    /** Absolute path the consumer moves the input file to when the exchange completes. */
    public static final String FINAL_PATH = "RagFinalPath";
    public static final String CORRELATION_HEADER = "RagCorrelationId";

    private final StreamingIngestionService streamingIngestionService;
    private final IngestionInstanceLock instanceLock;

    @Value("${document.archive.path}")
    private String archiveFolder;

    @Value("${document.failure.path}")
    private String failureFolder;

    /**
     * Registers the file polling route. Defaults to {@code true}, so normal ingestion behaviour is
     * unchanged; the hermetic test configuration sets it to {@code false} (M1.1-A, TEST-003), in which
     * case the {@code document-file-polling} route and its file consumer are never created.
     */
    @Value("${document.polling.enabled:true}")
    private boolean pollingEnabled;

    /** Interval of the {@code changed} read lock (ms); the file must be unchanged for this long. */
    @Value("${document.read-lock-check-interval:5000}")
    private long readLockCheckInterval;

    public DocumentIngestionRoute(StreamingIngestionService streamingIngestionService,
                                  ObjectProvider<IngestionRecovery> recovery,
                                  ObjectProvider<IngestionInstanceLock> instanceLock) {
        this.streamingIngestionService = streamingIngestionService;
        // The single-instance lock is acquired and startup recovery (when enabled) completes before any file
        // is consumed (REV-B2B-03).
        this.instanceLock = instanceLock.getIfAvailable();
        recovery.ifAvailable(r -> { });
    }

    @Override
    public void configure() throws Exception {

        onException(Exception.class)
            .handled(true)
            .to("direct:ingestion-error");

        from("direct:ingest-document")
            .routeId("document-ingestion-route")
            .log("Received document for ingestion: ${header.filename}")
            .process(this::ingest)
            .to("direct:ingestion-success");

        from("direct:ingestion-success")
            .routeId("ingestion-success-handler")
            .process(exchange -> target(exchange, archiveFolder))
            .log("Document ${header.filename} ${header.ingestionStatus}; moving it to ${header." + FINAL_PATH + "}");

        from("direct:ingestion-error")
            .routeId("ingestion-error-handler")
            .process(exchange -> {
                exchange.getIn().setHeader("ingestionStatus", "FAILED");
                Exception e = exchange.getProperty(Exchange.EXCEPTION_CAUGHT, Exception.class);
                if (e instanceof IngestionFailedException f) {
                    exchange.getIn().setHeader("ingestionFailureClass", f.failureClass().name());
                    exchange.getIn().setHeader("ingestionRetryable", f.retryable());
                }
                target(exchange, failureFolder);
            })
            .log(LoggingLevel.WARN, "Failed to ingest ${header.filename} (${header.ingestionFailureClass}, retryable="
                    + "${header.ingestionRetryable}): ${exception.message}; moving it to ${header." + FINAL_PATH + "}");

        if (!pollingEnabled) {
            log.warn("File polling route 'document-file-polling' is not registered (document.polling.enabled=false)");
            return;
        }

        if (instanceLock != null) {
            // Ownership lost (lock session gone): stop consuming files. Writes are refused by the fence anyway.
            instanceLock.onLoss(() -> {
                try {
                    getContext().getRouteController().stopRoute("document-file-polling");
                    log.error("Stopped route 'document-file-polling': this instance no longer owns ingestion");
                } catch (Exception e) {
                    log.error("Could not stop route 'document-file-polling' after ownership loss", e);
                }
            });
        }

        String failureDir = absolute(failureFolder);
        from("file:{{document.input.path}}"
            + "?include=.*\\.(pdf|PDF|xlsx|XLSX|docx|DOCX|txt|TXT|md|MD|markdown|MARKDOWN)"
            + "&noop=false"
            + "&preMove=inprogress"
            + "&readLock=changed"
            + "&readLockCheckInterval=" + readLockCheckInterval
            + "&delay={{document.poll-interval}}"
            + "&initialDelay={{document.poll-initial-delay:5000}}"
            + "&delete=false"
            // One move, decided by the routes above; never a copy.
            + "&move=${header." + FINAL_PATH + "}"
            // Safety net if the exchange fails unhandled: still exactly one file, in the failure folder.
            + "&moveFailed=" + failureDir + "/${file:onlyname.noext}.unhandled-${date:now:yyyyMMddHHmmssSSS}.${file:ext}")
            .routeId("document-file-polling")
            .log("Picked up file: ${header.CamelFileName}")
            .setHeader("filename", simple("${header.CamelFileNameOnly}"))
            .setHeader("fileType", method(this, "extractFileType(${header.CamelFileNameOnly})"))
            .to("direct:ingest-document");
    }

    private void ingest(Exchange exchange) {
        File file = exchange.getIn().getBody(File.class);
        String filename = exchange.getIn().getHeader("filename", String.class);
        String fileType = exchange.getIn().getHeader("fileType", String.class);
        if (file == null || filename == null || fileType == null) {
            throw new IllegalArgumentException("Missing required parameters: file, filename, or fileType");
        }
        String correlationId = UUID.randomUUID().toString();
        exchange.getIn().setHeader(CORRELATION_HEADER, correlationId);
        MDC.put(StreamingIngestionService.CORRELATION_ID, correlationId);
        try {
            IngestionResult result = streamingIngestionService.ingestDocumentStreaming(file, filename, fileType);
            exchange.getIn().setHeader("ingestionStatus", result == null ? "SUCCEEDED" : result.status().name());
        } finally {
            MDC.remove(StreamingIngestionService.CORRELATION_ID);
        }
    }

    /** Sets {@link #FINAL_PATH}: {@code dir/name}, or {@code dir/name-N.ext} if that file exists. */
    static void target(Exchange exchange, String dir) {
        String name = exchange.getIn().getHeader(Exchange.FILE_NAME_ONLY, String.class);
        if (name == null) {
            name = exchange.getIn().getHeader("filename", String.class);
        }
        if (name == null) {
            return;
        }
        exchange.getIn().setHeader(FINAL_PATH, uniqueTarget(new File(dir), name));
    }

    static String uniqueTarget(File dir, String name) {
        File candidate = new File(dir, name);
        int dot = name.lastIndexOf('.');
        String base = dot > 0 ? name.substring(0, dot) : name;
        String ext = dot > 0 ? name.substring(dot) : "";
        for (int n = 1; candidate.exists(); n++) {
            candidate = new File(dir, base + "-" + n + ext);
        }
        return candidate.getAbsolutePath().replace('\\', '/');
    }

    private static String absolute(String path) {
        return new File(path).getAbsolutePath().replace('\\', '/');
    }

    /**
     * Extract file type from filename
     */
    public String extractFileType(String filename) {
        if (filename == null || !filename.contains(".")) {
            return "txt";
        }
        return filename.substring(filename.lastIndexOf(".") + 1).toLowerCase();
    }
}
