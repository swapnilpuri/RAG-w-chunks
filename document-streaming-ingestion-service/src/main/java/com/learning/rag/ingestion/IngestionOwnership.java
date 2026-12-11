package com.learning.rag.ingestion;

import org.springframework.jdbc.core.JdbcTemplate;

import java.util.function.Function;

/**
 * Single-instance ingestion ownership (ADR-0002, REV-B2B-03, REV-B2B-03-R1). Every ingestion write runs
 * through {@link #inOwnedTransaction(Function)}; there is no other write path and no way to switch
 * ownership off in a running service.
 *
 * <p>The production implementation is {@link IngestionInstanceLock}. The only other implementation is a
 * test double in the hermetic test infrastructure (src/test), which owns nothing and refuses every write.
 */
public interface IngestionOwnership {

    /** Whether this instance currently owns ingestion (in-memory view of the ownership session). */
    boolean owned();

    /**
     * Fails fast, without a database round trip, when this instance does not own ingestion.
     *
     * @throws IngestionOwnershipException when it does not
     */
    void assertOwned();

    /**
     * Runs {@code work} as one short database transaction that can only commit while this instance owns
     * ingestion. The {@link JdbcTemplate} passed to {@code work} is bound to that transaction; it must not be
     * kept or used after {@code work} returns. {@code work} must not call a provider.
     *
     * @throws IngestionOwnershipException when this instance does not (or no longer) own ingestion; the
     *                                     transaction is then rolled back
     */
    <T> T inOwnedTransaction(Function<JdbcTemplate, T> work);

    /** Registers an action run once, on its own thread, when ownership is lost. */
    void onLoss(Runnable listener);
}
