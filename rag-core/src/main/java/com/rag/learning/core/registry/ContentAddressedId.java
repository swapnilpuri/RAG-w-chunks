package com.rag.learning.core.registry;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Identity of an immutable, versioned configuration (ADR-0005; FR-EMB-004, FR-MDL-008..011, FR-RET-020,
 * FR-CHAT-008): {@code <kind>:<name>:<first 16 hex digits of sha256(canonical body)>}. Changing any parameter
 * changes the body and therefore the id, so a new version exists by construction.
 */
public record ContentAddressedId(Kind kind, String name, String hash, String canonicalBody, String bodySha256) {

    /** Configuration kinds and their id prefixes. */
    public enum Kind {
        EMBEDDING("embedding"),
        MODEL("model"),
        PROMPT("prompt"),
        STRATEGY("strategy"),
        PRICE("price");

        private final String prefix;

        Kind(String prefix) {
            this.prefix = prefix;
        }

        public String prefix() {
            return prefix;
        }
    }

    /** Names are lower-case words joined by hyphens, 1 to 63 characters. */
    public static final Pattern NAME = Pattern.compile("^[a-z0-9][a-z0-9-]{0,62}$");
    /** A full id. */
    public static final Pattern ID = Pattern.compile("^(embedding|model|prompt|strategy|price):[a-z0-9][a-z0-9-]{0,62}:[0-9a-f]{16}$");

    public static ContentAddressedId of(Kind kind, String name, Map<String, ?> body) {
        if (kind == null || name == null || !NAME.matcher(name).matches()) {
            throw new IllegalArgumentException("invalid configuration name: " + name);
        }
        String canonical = CanonicalJson.write(body);
        String sha = sha256(canonical);
        return new ContentAddressedId(kind, name, sha.substring(0, 16), canonical, sha);
    }

    public String id() {
        return kind.prefix() + ":" + name + ":" + hash;
    }

    /**
     * The 64-bit hash prefix as a signed long: the registry's {@code content_key}, which chunks reference
     * (equal to PostgreSQL's {@code ('x' || hash)::bit(64)::bigint}).
     */
    public long contentKey() {
        return contentKey(hash);
    }

    /** The content key of a 16-hex-digit hash prefix. */
    public static long contentKey(String hash16) {
        if (hash16 == null || !hash16.matches("[0-9a-f]{16}")) {
            throw new IllegalArgumentException("not a 16-digit hash prefix");
        }
        return Long.parseUnsignedLong(hash16, 16);
    }

    public static boolean isValid(String id) {
        return id != null && ID.matcher(id).matches();
    }

    public static String sha256(String text) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    @Override
    public String toString() {
        return id();
    }
}
