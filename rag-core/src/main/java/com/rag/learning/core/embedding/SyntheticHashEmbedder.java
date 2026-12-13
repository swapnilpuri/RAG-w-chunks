package com.rag.learning.core.embedding;

import com.rag.learning.core.registry.ContentAddressedId;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * A deterministic, <b>synthetic</b> text embedder (ADR-0008 §2): seeded feature hashing of lower-case words and
 * word bigrams (a short English stop-word list removed) into a unit vector. There is no model and no network; the
 * same text, dimensions and seed always give the same vector on every machine. Its vectors describe word overlap
 * only, never meaning, so results obtained with it describe the retrieval pipeline, not semantic quality, and are
 * labelled synthetic wherever they appear. Its embedding profile is {@code embedding:synthetic-hash-<dims>:...}.
 */
public final class SyntheticHashEmbedder {

    static final Set<String> STOP_WORDS = Set.of("a", "an", "and", "are", "as", "at", "be", "by", "does", "for", "from",
            "how", "in", "is", "it", "its", "of", "on", "or", "that", "the", "their", "this", "to", "was", "what",
            "when", "which", "who", "why", "with");
    /** Each feature adds to this many positions. */
    static final int PROBES = 4;

    private final int dimensions;
    private final long seed;

    public SyntheticHashEmbedder(int dimensions, long seed) {
        if (dimensions < 8) {
            throw new IllegalArgumentException("dimensions must be at least 8");
        }
        this.dimensions = dimensions;
        this.seed = seed;
    }

    /** The registered profile of these vectors; the body says they are synthetic. */
    public ContentAddressedId profile() {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("provider", "synthetic");
        body.put("method", "feature-hashing");
        body.put("features", "lowercase-words-and-bigrams-minus-stop-words");
        body.put("probes", PROBES);
        body.put("dimensions", dimensions);
        body.put("seed", seed);
        body.put("synthetic", true);
        return ContentAddressedId.of(ContentAddressedId.Kind.EMBEDDING, "synthetic-hash-" + dimensions, body);
    }

    static List<String> words(String text) {
        List<String> words = new ArrayList<>();
        for (String w : text.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}]+")) {
            if (!w.isEmpty() && !STOP_WORDS.contains(w)) {
                words.add(w);
            }
        }
        return words;
    }

    /** A unit vector; text without any feature maps to a fixed unit vector. */
    public float[] embed(String text) {
        double[] v = new double[dimensions];
        List<String> words = words(text == null ? "" : text);
        for (int i = 0; i < words.size(); i++) {
            add(v, words.get(i), 1.0);
            if (i + 1 < words.size()) {
                add(v, words.get(i) + " " + words.get(i + 1), 0.5);
            }
        }
        double norm = 0;
        for (double x : v) {
            norm += x * x;
        }
        float[] out = new float[dimensions];
        if (norm == 0) {
            out[0] = 1f;
            return out;
        }
        norm = Math.sqrt(norm);
        for (int i = 0; i < dimensions; i++) {
            out[i] = (float) (v[i] / norm);
        }
        return out;
    }

    private void add(double[] v, String feature, double weight) {
        byte[] h = sha256(seed + ":" + feature);
        for (int j = 0; j < PROBES; j++) {
            long word = ((h[4 * j] & 0xffL) << 24) | ((h[4 * j + 1] & 0xffL) << 16) | ((h[4 * j + 2] & 0xffL) << 8) | (h[4 * j + 3] & 0xffL);
            int index = (int) (word % dimensions);
            v[index] += (h[16 + j] & 1) == 0 ? weight : -weight;
        }
    }

    private static byte[] sha256(String s) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
