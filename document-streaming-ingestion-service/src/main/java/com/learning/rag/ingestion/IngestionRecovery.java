package com.learning.rag.ingestion;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Startup recovery (Batch 2B, DEF-008, AC-M1.2-06). Before the file route starts, documents left PENDING by
 * a run that stopped mid-ingestion are removed with their chunks, and jobs left RUNNING are marked FAILED
 * with {@link IngestionFailureClass#INTERRUPTED} (retryable). Readers never saw those documents.
 *
 * <p>The single-instance boundary is enforced, not assumed (REV-B2B-03): recovery runs only after this
 * instance acquired the {@link IngestionInstanceLock}, and the store re-checks the lock inside the recovery
 * transaction. A second instance fails to acquire the lock and never gets here, so it cannot remove another
 * live instance's in-flight staging. Recovery without the lock is refused at startup.
 */
@Component
@ConditionalOnProperty(name = "rag.ingestion.recover-on-startup", havingValue = "true", matchIfMissing = true)
@Slf4j
public class IngestionRecovery implements InitializingBean {

    private final IngestionStore store;
    private volatile int[] recovered = {0, 0};

    private final IngestionInstanceLock lock;

    public IngestionRecovery(IngestionStore store, ObjectProvider<IngestionInstanceLock> lock) {
        this.store = store;
        this.lock = lock.getIfAvailable();
    }

    @Override
    public void afterPropertiesSet() {
        if (lock == null) {
            throw new IllegalStateException("rag.ingestion.recover-on-startup=true requires the single-instance ingestion "
                    + "lock (rag.ingestion.instance-lock.enabled=true): recovery removes every PENDING document and "
                    + "must never run while another instance may be ingesting (ADR-0002)");
        }
        lock.assertOwned();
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
