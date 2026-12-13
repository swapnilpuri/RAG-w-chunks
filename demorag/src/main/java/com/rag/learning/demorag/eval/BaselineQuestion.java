package com.rag.learning.demorag.eval;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** One question of the synthetic evaluation dataset v1 ({@code synthetic-data/evaluation/questions.jsonl}). */
public record BaselineQuestion(String id, String question, Set<String> expectedSources, boolean shouldAnswer) {

    public BaselineQuestion {
        expectedSources = Set.copyOf(expectedSources);
    }

    /** Parses JSON Lines; blank lines are skipped. */
    public static List<BaselineQuestion> parse(String jsonl) throws IOException {
        ObjectMapper json = new ObjectMapper();
        List<BaselineQuestion> questions = new ArrayList<>();
        for (String line : jsonl.split("\n")) {
            if (line.isBlank()) {
                continue;
            }
            JsonNode q = json.readTree(line);
            Set<String> sources = new LinkedHashSet<>();
            q.path("expected_sources").forEach(s -> sources.add(s.asText()));
            questions.add(new BaselineQuestion(q.path("id").asText(), q.path("question").asText(), sources,
                    q.path("should_answer").asBoolean(true)));
        }
        return questions;
    }
}
