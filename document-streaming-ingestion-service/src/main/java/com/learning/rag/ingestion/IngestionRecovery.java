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
 * <p>The single-instance boundary is enforced, not assumed (REV-B2B-03, REV-B2B-03-R1): the ownership bean
 * is mandatory and acquired before this bean, and the recovery transaction runs on the ownership session.
 * A second instance fails to acquire ownership and never gets here, so it cannot remove another live
 * instance's in-flight staging. Setting {@code rag.ingestion.recover-on-startup=false} only skips recovery;
 * it never disables ownership.
 */
@Component
@ConditionalOnProperty(name = "rag.ingestion.recover-on-startup", havingValue = "true", matchIfMissing = true)
@Slf4j
public class IngestionRecovery implements InitializingBean {

    private final IngestionStore store;
    private final IngestionOwnership ownership;
    private volatile int[] recovered = {0, 0};

    public IngestionRecovery(IngestionStore store, IngestionOwnership ownership) {
        this.store = store;
        this.ownership = java.util.Objects.requireNonNull(ownership, "recovery requires ingestion ownership (ADR-0002)");
    }

    @Override
    public void afterPropertiesSet() {
        ownership.assertOwned();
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
