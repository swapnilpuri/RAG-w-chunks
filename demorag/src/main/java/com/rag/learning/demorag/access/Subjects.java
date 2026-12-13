package com.rag.learning.demorag.access;

import jakarta.servlet.http.HttpServletRequest;

import java.util.regex.Pattern;

/**
 * Principal subjects (ADR-0007): {@code apikey:key-xxxxxxxx} (the fingerprint of an API key, never the key),
 * {@code oidc:<sub>} (after DR-G2-HD11B) and {@code anonymous} (security disabled, development only). The
 * pattern is the one the V5 schema enforces.
 */
public final class Subjects {

    /** Request attribute set by the authentication filter; read only through {@link #of(HttpServletRequest)}. */
    public static final String ATTRIBUTE = "com.rag.learning.demorag.access.subject";
    public static final String ANONYMOUS = "anonymous";
    public static final Pattern PATTERN =
            Pattern.compile("^(apikey:key-[0-9a-f]{8}|oidc:[A-Za-z0-9._@:-]{1,180}|anonymous)$");

    private Subjects() {
    }

    public static boolean isValid(String subject) {
        return subject != null && PATTERN.matcher(subject).matches();
    }

    /** The subject of an API-key fingerprint such as {@code key-0a1b2c3d}. */
    public static String ofApiKey(String fingerprint) {
        String subject = "apikey:" + fingerprint;
        if (!isValid(subject)) {
            throw new IllegalArgumentException("invalid API-key fingerprint");
        }
        return subject;
    }

    /**
     * The authenticated subject of the request. The filter always sets it before any API handler runs; a request
     * without it (a filter ordering defect) is treated as anonymous, which grants only open knowledge bases.
     */
    public static String of(HttpServletRequest request) {
        Object value = request == null ? null : request.getAttribute(ATTRIBUTE);
        return value instanceof String s && isValid(s) ? s : ANONYMOUS;
    }
}
