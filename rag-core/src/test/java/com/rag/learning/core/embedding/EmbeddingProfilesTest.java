package com.rag.learning.core.embedding;

import com.rag.learning.core.registry.ContentAddressedId;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class EmbeddingProfilesTest {

    private static EmbeddingClientSettings settings(String url, int maxInput, String key, int timeout) {
        return new EmbeddingClientSettings(3072, maxInput, 10, key, url, timeout, timeout, timeout, 3, 1000);
    }

    private static final String URL =
            "https://generativelanguage.googleapis.com/v1beta/models/gemini-embedding-001:embedContent";

    @Test
    void theGeminiProfileNamesTheModelAndCoversEveryVectorDeterminingSetting() {
        ContentAddressedId profile = EmbeddingProfiles.gemini(settings(URL, 8000, "k1", 5000));
        assertThat(profile.id()).matches("^embedding:gemini-embedding-001:[0-9a-f]{16}$");
        assertThat(profile.canonicalBody()).isEqualTo("{\"dimensions\":3072,\"maxInputChars\":8000,"
                + "\"model\":\"gemini-embedding-001\",\"provider\":\"gemini\",\"taskType\":\"unspecified\"}");
        // The input limit changes the vectors of long chunks, so it changes the profile.
        assertThat(EmbeddingProfiles.gemini(settings(URL, 4000, "k1", 5000)).id()).isNotEqualTo(profile.id());
    }

    @Test
    void credentialsAndTransportSettingsDoNotChangeTheProfile() {
        ContentAddressedId a = EmbeddingProfiles.gemini(settings(URL, 8000, "k1", 5000));
        ContentAddressedId b = EmbeddingProfiles.gemini(settings(URL, 8000, "another-key", 30000));
        assertThat(b.id()).isEqualTo(a.id());
        assertThat(a.canonicalBody()).doesNotContain("k1").doesNotContain("another-key");
    }

    @Test
    void modelNamesAreNormalisedToRegistryNames() {
        assertThat(EmbeddingProfiles.geminiModel(null)).isEqualTo("unknown");
        assertThat(EmbeddingProfiles.geminiModel("http://localhost/embed")).isEqualTo("unknown");
        assertThat(EmbeddingProfiles.profileName("Text_Embedding.004")).isEqualTo("text-embedding-004");
        assertThat(EmbeddingProfiles.profileName("--")).isEqualTo("unknown");
        assertThat(EmbeddingProfiles.profileName("a".repeat(70))).hasSize(63);
    }

    @Test
    void theLegacyProfileMatchesMigrationV4() {
        ContentAddressedId legacy = EmbeddingProfiles.legacyUnversioned();
        // The exact body inserted by V4__registry_provenance_traces_usage.sql (RegistryGrantsIT checks the row).
        assertThat(legacy.canonicalBody()).isEqualTo("{\"dimensions\":3072,\"model\":\"unrecorded\","
                + "\"note\":\"embeddings stored before migration V4\",\"provider\":\"unrecorded\"}");
        assertThat(legacy.id()).startsWith("embedding:legacy-unversioned:");
    }
}
