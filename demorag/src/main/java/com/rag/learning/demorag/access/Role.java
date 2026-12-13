package com.rag.learning.demorag.access;

/** Application roles (ADR-0007). Every authenticated principal is a {@link #READER}. */
public enum Role {
    /** Ask, retrieve, read own traces, within the readable knowledge bases. */
    READER,
    /** Manage the documents of permitted knowledge bases (M6.1). */
    KB_EDITOR,
    /** Run evaluations and baselines (M4). */
    EVALUATOR,
    /** Manage roles and grants, read audit, read registries and all traces. */
    ADMIN
}
