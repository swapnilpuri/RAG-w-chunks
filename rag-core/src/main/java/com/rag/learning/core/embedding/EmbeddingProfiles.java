package com.rag.learning.core.embedding;

import com.rag.learning.core.registry.ContentAddressedId;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Embedding profiles (ADR-0005, FR-EMB-004): the content-addressed identity of everything that determines
 * an embedding vector, so every stored vector names the profile that produced it and vectors of different
 * profiles are never compared silently.
 *
 * <p>The profile body holds the provider, the model (taken from the endpoint URL, where Gemini carries it),
 * the dimension, the input limit (texts are truncated to it before embedding) and the task type (none is
 * sent, recorded as {@code unspecified}). Credentials, timeouts and retry settings do not change a vector and
 * are not part of the profile.
 */
public final class EmbeddingProfiles {

    /** Profile name of embeddings stored before migration V4 (their model was not recorded). */
    public static final String LEGACY_NAME = "legacy-unversioned";

    private static final Pattern GEMINI_MODEL = Pattern.compile("/models/([^/:?]+)");

    private EmbeddingProfiles() {
    }

    /** The profile of {@link GeminiEmbeddingClient} with these settings. */
    public static ContentAddressedId gemini(EmbeddingClientSettings settings) {
        String model = geminiModel(settings.apiUrl());
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("provider", "gemini");
        body.put("model", model);
        body.put("dimensions", settings.dimension());
        body.put("maxInputChars", settings.maxInputLength());
        body.put("taskType", "unspecified");
        return ContentAddressedId.of(ContentAddressedId.Kind.EMBEDDING, profileName(model), body);
    }

    /**
     * The profile that migration V4 assigns to every embedding stored before it; the body must stay
     * byte-identical to the one in {@code V4__registry_provenance_traces_usage.sql}.
     */
    public static ContentAddressedId legacyUnversioned() {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("provider", "unrecorded");
        body.put("model", "unrecorded");
        body.put("dimensions", 3072);
        body.put("note", "embeddings stored before migration V4");
        return ContentAddressedId.of(ContentAddressedId.Kind.EMBEDDING, LEGACY_NAME, body);
    }

    /** The model segment of a Gemini endpoint such as {@code .../models/gemini-embedding-001:embedContent}. */
    static String geminiModel(String apiUrl) {
        if (apiUrl != null) {
            Matcher m = GEMINI_MODEL.matcher(apiUrl);
            if (m.find()) {
                return m.group(1);
            }
        }
        return "unknown";
    }

    /** A registry name for a model id: lower case, other characters as hyphens, at most 63 characters. */
    static String profileName(String model) {
        String name = model.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("^-+|-+$", "");
        if (name.isEmpty()) {
            name = "unknown";
        }
        return name.length() > 63 ? name.substring(0, 63).replaceAll("-+$", "") : name;
    }
}
