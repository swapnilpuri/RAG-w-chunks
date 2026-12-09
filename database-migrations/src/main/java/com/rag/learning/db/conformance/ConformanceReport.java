package com.rag.learning.db.conformance;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Result of a schema conformance check: observed facts and every issue found. A report with no issues
 * conforms. Never contains row data or credentials.
 */
public record ConformanceReport(ConformanceMode mode, Map<String, String> facts, List<ConformanceIssue> issues) {

    public boolean conforms() {
        return issues.isEmpty();
    }

    public boolean has(ConformanceIssue.Code code) {
        return issues.stream().anyMatch(i -> i.code() == code);
    }

    /** Human-readable, multi-line summary for logs and command-line output. */
    public String describe() {
        StringBuilder sb = new StringBuilder();
        sb.append("schema conformance (").append(mode).append("): ")
                .append(conforms() ? "CONFORMS" : "DOES NOT CONFORM (" + issues.size() + " issue(s))").append('\n');
        facts.forEach((k, v) -> sb.append("  fact ").append(k).append(" = ").append(v).append('\n'));
        issues.forEach(i -> sb.append("  issue ").append(i).append('\n'));
        return sb.toString();
    }

    public String issueCodes() {
        return issues.stream().map(i -> i.code().name()).distinct().collect(Collectors.joining(","));
    }
}
