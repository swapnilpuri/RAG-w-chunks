package com.learning.rag.ingestion;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Startup recovery (Batch 2B, DEF-008, AC-M1.2-06). Before the file route starts, documents left PENDING by
 * a run that stopped mid-ingestion are removed with their chunks, and jobs left RUNNING are marked FAILED
 * with {@link IngestionFailureClass#INTERRUPTED} (retryable). Readers never saw those documents.
 *
 * <p>Assumption: one ingestion service instance per database (the current deployment model). With several
 * instances this would remove another instance's in-flight staging; multi-instance ingestion needs leases
 * and is out of scope (documented in ADR-002).
 */
@Component
@ConditionalOnProperty(name = "rag.ingestion.recover-on-startup", havingValue = "true", matchIfMissing = true)
@Slf4j
public class IngestionRecovery implements InitializingBean {

    private final IngestionStore store;
    private volatile int[] recovered = {0, 0};

    public IngestionRecovery(IngestionStore store) {
        this.store = store;
    }

    @Override
    public void afterPropertiesSet() {
        recovered = store.recoverInterrupted();
        if (recovered[0] > 0 || recovered[1] > 0) {
            log.warn("Startup recovery removed {} staged (PENDING) document(s) and marked {} interrupted job(s) FAILED",
                    recovered[0], recovered[1]);
        } else {
            log.info("Startup recovery: no interrupted ingestion");
        }
    }

    /** {removed PENDING documents, interrupted jobs} of the last recovery. */
    public int[] recovered() {
        return recovered.clone();
    }
}
