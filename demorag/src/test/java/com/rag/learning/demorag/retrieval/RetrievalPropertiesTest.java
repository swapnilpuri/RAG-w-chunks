package com.rag.learning.demorag.retrieval;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import com.rag.learning.demorag.config.RetrievalProperties;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

import static org.assertj.core.api.Assertions.assertThat;

/** M1.1-C: retrieval settings bind from rag.retrieval.* and invalid combinations are rejected. */
class RetrievalPropertiesTest {

    private static jakarta.validation.ValidatorFactory factory;
    private static Validator validator;

    @BeforeAll
    static void validator() {
        factory = Validation.buildDefaultValidatorFactory();
        validator = factory.getValidator();
    }

    @AfterAll
    static void close() {
        factory.close();
    }

    private static RetrievalProperties bind(Map<String, String> values) {
        Map<String, String> all = new HashMap<>(values);
        return new Binder(new MapConfigurationPropertySource(all))
                .bindOrCreate("rag.retrieval", RetrievalProperties.class);
    }

    private static Set<String> violations(Map<String, String> values) {
        return validator.validate(bind(values)).stream().map(ConstraintViolation::getMessage).collect(Collectors.toSet());
    }

    @Test
    void defaultsAndThePackagedValuesAreValid() {
        RetrievalProperties defaults = bind(Map.of());
        assertThat(validator.validate(defaults)).isEmpty();
        assertThat(defaults.getMode()).isEqualTo(RetrievalProperties.Mode.ANN);
        assertThat(defaults.isFallbackToExact()).isTrue();
        RetrievalProperties packaged = bind(Map.of("rag.retrieval.top-k", "5", "rag.retrieval.candidates", "40",
                "rag.retrieval.ef-search", "100", "rag.retrieval.similarity-threshold", "0.3", "rag.retrieval.mode", "EXACT"));
        assertThat(validator.validate(packaged)).isEmpty();
        assertThat(packaged.getMode()).isEqualTo(RetrievalProperties.Mode.EXACT);
        assertThat(packaged.getEfSearch()).isEqualTo(100);
    }

    @Test
    void candidatesBelowTopKAreRejected() {
        assertThat(violations(Map.of("rag.retrieval.top-k", "10", "rag.retrieval.candidates", "5")))
                .anyMatch(m -> m.contains("candidates must be greater than or equal to rag.retrieval.top-k"));
    }

    @Test
    void efSearchBelowCandidatesOrAbovePgvectorMaximumIsRejected() {
        assertThat(violations(Map.of("rag.retrieval.candidates", "50", "rag.retrieval.ef-search", "49")))
                .anyMatch(m -> m.contains("ef-search must be greater than or equal to rag.retrieval.candidates"));
        assertThat(violations(Map.of("rag.retrieval.ef-search", "1001"))).isNotEmpty();
    }

    @Test
    void nonPositiveValuesAndInvalidThresholdsAreRejected() {
        assertThat(violations(Map.of("rag.retrieval.top-k", "0"))).isNotEmpty();
        assertThat(violations(Map.of("rag.retrieval.candidates", "0", "rag.retrieval.top-k", "1"))).isNotEmpty();
        assertThat(violations(Map.of("rag.retrieval.similarity-threshold", "1.5")))
                .anyMatch(m -> m.contains("similarity-threshold"));
        assertThat(violations(Map.of("rag.retrieval.similarity-threshold", "NaN")))
                .anyMatch(m -> m.contains("similarity-threshold"));
    }
}
