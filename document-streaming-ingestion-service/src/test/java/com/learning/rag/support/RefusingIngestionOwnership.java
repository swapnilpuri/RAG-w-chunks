package com.learning.rag.support;

import com.learning.rag.ingestion.IngestionOwnership;
import com.learning.rag.ingestion.IngestionOwnershipException;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.function.Function;

/**
 * Test double of {@link IngestionOwnership} for hermetic contexts, which have no database (REV-B2B-03-R1).
 * It owns nothing and refuses every ingestion write, so a hermetic context that reaches the pipeline fails
 * closed exactly like a production instance without ownership. Deliberately not a Spring component: it is
 * only ever registered by {@link HermeticIngestionOwnershipOverride}.
 */
public final class RefusingIngestionOwnership implements IngestionOwnership {

    static final String MESSAGE = "hermetic test context: no database and no ingestion ownership; the write is refused";

    @Override
    public boolean owned() {
        return false;
    }

    @Override
    public void assertOwned() {
        throw new IngestionOwnershipException(MESSAGE);
    }

    @Override
    public <T> T inOwnedTransaction(Function<JdbcTemplate, T> work) {
        throw new IngestionOwnershipException(MESSAGE);
    }

    @Override
    public void onLoss(Runnable listener) {
        // never owned, never lost
    }
}
