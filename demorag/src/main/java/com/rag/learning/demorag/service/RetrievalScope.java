package com.rag.learning.demorag.service;

import com.rag.learning.core.scope.KnowledgeBaseId;

import java.util.List;

/**
 * What one retrieval may see (M3.2, ADR-0007, NFR-DAC-001): the readable knowledge bases and the subject
 * whose document-ACL entries apply. Every retrieval statement filters on it in SQL, before ranking, so content
 * outside the scope never becomes a candidate, a context item, a citation or a prompt.
 *
 * <p>A document with document-ACL rows is visible only when one of them names {@code subject}. The empty
 * subject names nobody (the schema refuses empty subjects), so ACL-restricted documents are never visible
 * through {@link #legacyDefault()}.
 */
public record RetrievalScope(List<String> knowledgeBaseIds, String subject) {

    public RetrievalScope {
        knowledgeBaseIds = List.copyOf(knowledgeBaseIds);
        for (String kb : knowledgeBaseIds) {
            if (!KnowledgeBaseId.isValid(kb)) {
                throw new IllegalArgumentException("invalid knowledge-base id in scope");
            }
        }
        subject = subject == null ? "" : subject;
    }

    /** The scope of the method signatures that predate M3.2: the default knowledge base, no ACL subject. */
    public static RetrievalScope legacyDefault() {
        return new RetrievalScope(List.of(KnowledgeBaseId.DEFAULT_VALUE), "");
    }

    public boolean empty() {
        return knowledgeBaseIds.isEmpty();
    }

    String[] kbArray() {
        return knowledgeBaseIds.toArray(String[]::new);
    }
}
