package com.learning.rag.ingestion;

import com.rag.learning.core.registry.ContentAddressedId;

import java.util.Map;

/** Embedding profiles of the synthetic test vectors (no provider is ever called in tests). */
final class TestEmbeddingProfiles {

    /** The profile of the synthetic unit vectors the ingestion tests store. */
    static final ContentAddressedId SYNTHETIC = ContentAddressedId.of(ContentAddressedId.Kind.EMBEDDING,
            "synthetic-test-vectors", Map.of("provider", "synthetic", "model", "unit-vectors", "dimensions", 3072));

    private TestEmbeddingProfiles() {
    }
}
