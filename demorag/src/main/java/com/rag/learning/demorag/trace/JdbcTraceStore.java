package com.rag.learning.demorag.trace;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rag.learning.demorag.registry.ConfigurationRegistrar;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.Timestamp;
import java.util.List;

/**
 * Stores traces as the query role with INSERT only (ADR-0006 §3): the redacted request and response, then the
 * steps, in one transaction. The configuration versions a trace references are registered first (ADR-0005 §3).
 */
@Component
public class JdbcTraceStore implements TraceStore {

    static final String TRACE_SQL = "INSERT INTO rag_trace (trace_id, correlation_id, subject, endpoint, "
            + "strategy_config_id, embedding_profile_id, model_config_id, prompt_version_id, status, error_code, "
            + "capture, started_at, duration_ms, input_tokens, output_tokens, cost, price_version, request, response) "
            + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, CAST(? AS jsonb), CAST(? AS jsonb)) "
            + "ON CONFLICT (trace_id) DO NOTHING";
    static final String STEP_SQL = "INSERT INTO rag_trace_step (trace_id, step_index, name, started_offset_ms, "
            + "duration_ms, detail) VALUES (?, ?, ?, ?, ?, CAST(? AS jsonb))";

    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final ConfigurationRegistrar registrar;
    private final ObjectMapper json = new ObjectMapper();

    public JdbcTraceStore(JdbcTemplate jdbc, PlatformTransactionManager transactionManager,
                          ConfigurationRegistrar registrar) {
        this.jdbc = jdbc;
        this.tx = new TransactionTemplate(transactionManager);
        this.registrar = registrar;
    }

    @Override
    public void store(ExecutionTrace trace, TraceCapture capture) throws JsonProcessingException {
        String request = json.writeValueAsString(TraceRedactor.request(trace, capture));
        String response = json.writeValueAsString(TraceRedactor.response(trace, capture));
        List<TraceRecorder.Step> steps = trace.steps();
        String[] details = new String[steps.size()];
        for (int i = 0; i < details.length; i++) {
            details[i] = json.writeValueAsString(TraceRedactor.stepDetail(steps.get(i), capture));
        }
        if (registrar != null) {
            registrar.registerPending(); // never throws; a version left pending is retried with the next trace
        }
        tx.executeWithoutResult(status -> {
            int inserted = jdbc.update(TRACE_SQL, trace.traceId(), trace.correlationId(), trace.subject(),
                    trace.endpoint(), trace.strategyConfigId(), trace.embeddingProfileId(), trace.modelConfigId(),
                    trace.promptVersionId(), trace.status(), trace.errorCode(), capture.name(),
                    Timestamp.from(trace.startedAt()), trace.durationMs(), trace.inputTokens(), trace.outputTokens(),
                    trace.cost(), trace.priceVersion(), request, response);
            if (inserted == 0) {
                return; // the same trace id twice (a retried client trace): the first one is kept
            }
            for (int i = 0; i < steps.size(); i++) {
                TraceRecorder.Step step = steps.get(i);
                jdbc.update(STEP_SQL, trace.traceId(), i, step.name(), step.startedOffsetMs(), step.durationMs(),
                        details[i]);
            }
        });
    }
}
