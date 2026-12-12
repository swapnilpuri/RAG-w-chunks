package com.rag.learning.demorag.service;

import com.rag.learning.demorag.access.Subjects;
import com.rag.learning.demorag.trace.TraceRecorder;

import java.util.List;

/**
 * One question with its access context (ADR-0007): the authenticated subject and the knowledge bases the
 * request asks for (empty: every readable one). The pipeline resolves the retrieval scope from it.
 */
public record RagQuery(String query, String subject, List<String> knowledgeBaseIds, TraceRecorder recorder) {

    public RagQuery {
        subject = Subjects.isValid(subject) ? subject : Subjects.ANONYMOUS;
        knowledgeBaseIds = knowledgeBaseIds == null ? List.of() : List.copyOf(knowledgeBaseIds);
        recorder = recorder == null ? TraceRecorder.NOOP : recorder;
    }

    /** Without an execution trace. */
    public RagQuery(String query, String subject, List<String> knowledgeBaseIds) {
        this(query, subject, knowledgeBaseIds, TraceRecorder.NOOP);
    }

    /** A question of the anonymous principal over every open knowledge base (development and tests). */
    public static RagQuery anonymous(String query) {
        return new RagQuery(query, Subjects.ANONYMOUS, List.of());
    }
}
