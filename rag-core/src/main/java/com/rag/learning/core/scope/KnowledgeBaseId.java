package com.rag.learning.core.scope;

import java.util.regex.Pattern;

/**
 * Knowledge-base identifier (ADR-0007, NFR-TEN-001): {@code kb-} followed by lower-case letters, digits and
 * hyphens, at most 64 characters in total. Every content row carries one. Values that reach SQL or a
 * storage path are always validated here first (THREAT_MODEL T-04).
 */
public record KnowledgeBaseId(String value) {

    public static final Pattern PATTERN = Pattern.compile("^kb-[a-z0-9][a-z0-9-]{0,60}$");

    /** The knowledge base that every row created before M3.2 was assigned to by migration V5 (AC-M3.2-03). */
    public static final String DEFAULT_VALUE = "kb-default";
    public static final KnowledgeBaseId DEFAULT = new KnowledgeBaseId(DEFAULT_VALUE);

    public KnowledgeBaseId {
        if (value == null || !PATTERN.matcher(value).matches()) {
            throw new IllegalArgumentException("invalid knowledge-base id");
        }
    }

    public static boolean isValid(String value) {
        return value != null && PATTERN.matcher(value).matches();
    }

    @Override
    public String toString() {
        return value;
    }
}
