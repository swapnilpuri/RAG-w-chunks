package com.rag.learning.demorag.support;

import com.rag.learning.demorag.service.RagQuery;

import static org.mockito.ArgumentMatchers.argThat;

/** Mockito matchers for {@link RagQuery} arguments of mocked RAG services. */
public final class RagQueryMatchers {

    private RagQueryMatchers() {
    }

    /** A query with this text, whatever its access context. */
    public static RagQuery query(String text) {
        return argThat(q -> q != null && text.equals(q.query()));
    }

    /** Any query. */
    public static RagQuery anyQuery() {
        return argThat(q -> q != null);
    }
}
