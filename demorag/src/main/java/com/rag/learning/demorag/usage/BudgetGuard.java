package com.rag.learning.demorag.usage;

import com.rag.learning.core.registry.ContentAddressedId;
import com.rag.learning.demorag.api.RagErrorCode;
import com.rag.learning.demorag.api.RagPipelineException;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Locale;
import java.util.Map;

/**
 * Durable budgets enforced from the append-only usage ledger (ADR-0009 §2, FR-MDL-014, NFR-COST-001).
 *
 * <p>Before a provider call, {@link #reserve} checks the per-request token budget, then, in one transaction
 * serialised by a transaction-scoped advisory lock, today's (UTC) ledger sums for the subject (tokens and cost)
 * and for everybody (cost), and appends a {@code RESERVED} row with the estimate. A breach is
 * {@link RagErrorCode#BUDGET_EXCEEDED} before any call. After the call {@link #settle} appends an
 * {@code ADJUSTMENT} row with the difference to the real usage, when the provider reported it; no row is ever
 * updated. Because the state is in the database, the budgets hold across restarts and across instances that
 * share it (DR-BUDGET-01's single-instance constraint is lifted for these budgets).
 *
 * <p>A model without a configured price is refused before any call (fail closed): cost must be known for 100%
 * of provider calls. A failed call keeps its reservation (the provider may have charged it).
 */
@Component
public class BudgetGuard {

    public enum CallKind { EMBEDDING, GENERATION }

    /** A reservation to settle once the real usage is known. */
    public record Reservation(String subject, String traceId, String modelConfigId, String model, CallKind kind,
                              LocalDate day, int inputTokens, int outputTokens, PriceTable.Price price,
                              String priceVersion) {
    }

    private static final Logger log = LoggerFactory.getLogger(BudgetGuard.class);
    /** Advisory-lock key of the ledger (one lock: the global budget spans all subjects). */
    static final long LEDGER_LOCK = 0x7261675f6c656467L; // "rag_ledg"

    static final String REGISTER_SQL = "INSERT INTO rag_config_version (id, kind, name, body, body_sha256, content_key) "
            + "VALUES (?, ?, ?, ?, ?, ?) ON CONFLICT (id) DO NOTHING";
    static final String TOTALS_SQL = "SELECT coalesce(sum(input_tokens + output_tokens) FILTER (WHERE subject = ?), 0), "
            + "coalesce(sum(cost) FILTER (WHERE subject = ?), 0), coalesce(sum(cost), 0) "
            + "FROM rag_usage_ledger WHERE usage_day = ?";
    static final String INSERT_SQL = "INSERT INTO rag_usage_ledger (usage_day, subject, trace_id, model_config_id, "
            + "call_kind, entry, input_tokens, output_tokens, cost, price_version) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";

    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final UsageProperties properties;
    private final PriceTable prices;
    private final Clock clock;
    private final MeterRegistry meters;
    private final String chatModel;
    private final String embeddingModel;

    @org.springframework.beans.factory.annotation.Autowired
    public BudgetGuard(JdbcTemplate jdbc, PlatformTransactionManager transactionManager, UsageProperties properties,
                       MeterRegistry meters,
                       @org.springframework.beans.factory.annotation.Value("${spring.ai.google.genai.chat.options.model:unconfigured}")
                       String chatModel,
                       @org.springframework.beans.factory.annotation.Value("${spring.ai.google.genai.embedding.text.options.model:unconfigured}")
                       String embeddingModel) {
        this(jdbc, transactionManager, properties, meters, Clock.systemUTC(), chatModel, embeddingModel);
    }

    BudgetGuard(JdbcTemplate jdbc, PlatformTransactionManager transactionManager, UsageProperties properties,
                MeterRegistry meters, Clock clock, String chatModel, String embeddingModel) {
        this.chatModel = chatModel;
        this.embeddingModel = embeddingModel;
        this.jdbc = jdbc;
        this.tx = new TransactionTemplate(transactionManager);
        this.properties = properties;
        this.prices = PriceTable.of(properties.getPricing().getName(), properties.getPricing().getModels());
        this.meters = meters;
        this.clock = clock;
    }

    public PriceTable prices() {
        return prices;
    }

    /** The registry version of a model (kind MODEL): its exact name and provider. */
    static ContentAddressedId modelVersion(String model) {
        String name = model.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("^-+|-+$", "");
        if (name.isEmpty()) {
            name = "unnamed";
        }
        return ContentAddressedId.of(ContentAddressedId.Kind.MODEL, name.length() > 63 ? name.substring(0, 63) : name,
                Map.of("model", model));
    }

    /** Rough token estimate before the provider reports usage: about four characters per token, rounded up. */
    public static int estimateTokens(String text) {
        return text == null ? 0 : (int) Math.min(Integer.MAX_VALUE, (text.length() + 3L) / 4L);
    }

    public int estimatedOutputTokens() {
        return properties.getBudget().getEstimatedOutputTokens();
    }

    /** Reserves a generation with the configured chat model. */
    public Reservation reserveGeneration(String subject, String traceId, int inputTokens, int outputTokens) {
        return reserve(subject, traceId, chatModel, CallKind.GENERATION, inputTokens, outputTokens);
    }

    /** Reserves a query embedding with the configured embedding model (no output tokens). */
    public Reservation reserveEmbedding(String subject, String traceId, int inputTokens) {
        return reserve(subject, traceId, embeddingModel, CallKind.EMBEDDING, inputTokens, 0);
    }

    /** Checks the budgets and appends the reservation, or refuses with BUDGET_EXCEEDED before any call. */
    public Reservation reserve(String subject, String traceId, String model, CallKind kind, int inputTokens,
                               int outputTokens) {
        PriceTable.Price price = prices.price(model).orElseThrow(() -> {
            log.warn("Provider call refused: no price is configured for model {} (rag.pricing.models)", model);
            return new RagPipelineException(RagErrorCode.INVALID_CONFIGURATION,
                    "No price is configured for the model; provider calls are refused until one is.");
        });
        UsageProperties.Budget budget = properties.getBudget();
        long requested = (long) inputTokens + outputTokens;
        if (requested > budget.getPerRequestTokens()) {
            throw rejected("per-request");
        }
        BigDecimal cost = price.cost(inputTokens, outputTokens);
        LocalDate day = LocalDate.now(clock.withZone(ZoneOffset.UTC));
        ContentAddressedId modelVersion = modelVersion(model);
        ContentAddressedId priceVersion = prices.version();
        String refusal;
        try {
            refusal = tx.execute(status -> {
                jdbc.queryForObject("SELECT pg_advisory_xact_lock(?)", Object.class, LEDGER_LOCK);
                register(modelVersion);
                register(priceVersion);
                Totals totals = jdbc.queryForObject(TOTALS_SQL, (rs, n) -> new Totals(rs.getLong(1),
                        rs.getBigDecimal(2), rs.getBigDecimal(3)), subject, subject, day);
                if (totals.subjectTokens() + requested > budget.getSubjectDailyTokens()) {
                    return "subject-tokens";
                }
                if (totals.subjectCost().add(cost).compareTo(budget.getSubjectDailyCost()) > 0) {
                    return "subject-cost";
                }
                if (totals.globalCost().add(cost).compareTo(budget.getGlobalDailyCost()) > 0) {
                    return "global-cost";
                }
                jdbc.update(INSERT_SQL, day, subject, traceId, modelVersion.id(), kind.name(), "RESERVED",
                        inputTokens, outputTokens, cost, priceVersion.id());
                return null;
            });
        } catch (DataAccessException e) {
            throw new RagPipelineException(RagErrorCode.DATABASE_UNAVAILABLE, "The database is unavailable.", e);
        }
        if (refusal != null) {
            throw rejected(refusal);
        }
        record(kind, model, priceVersion.id(), inputTokens, outputTokens, cost);
        return new Reservation(subject, traceId, modelVersion.id(), model, kind, day, inputTokens, outputTokens, price,
                priceVersion.id());
    }

    /**
     * Appends the difference between the reservation and the real usage (which may be negative). Unknown usage
     * (null) keeps the reservation. Never throws: the answer is already produced.
     */
    public void settle(Reservation reservation, Integer actualInputTokens, Integer actualOutputTokens) {
        if (reservation == null || actualInputTokens == null || actualOutputTokens == null) {
            return;
        }
        int dIn = actualInputTokens - reservation.inputTokens();
        int dOut = actualOutputTokens - reservation.outputTokens();
        if (dIn == 0 && dOut == 0) {
            return;
        }
        BigDecimal dCost = reservation.price().cost(actualInputTokens, actualOutputTokens)
                .subtract(reservation.price().cost(reservation.inputTokens(), reservation.outputTokens()));
        try {
            jdbc.update(INSERT_SQL, reservation.day(), reservation.subject(), reservation.traceId(),
                    reservation.modelConfigId(), reservation.kind().name(), "ADJUSTMENT", dIn, dOut, dCost,
                    reservation.priceVersion());
            record(reservation.kind(), reservation.model(), reservation.priceVersion(), dIn, dOut, dCost);
        } catch (DataAccessException e) {
            log.warn("Usage adjustment not recorded ({}); the reservation stands", e.getClass().getSimpleName());
        }
    }

    private record Totals(long subjectTokens, BigDecimal subjectCost, BigDecimal globalCost) {
    }

    private void register(ContentAddressedId version) {
        jdbc.update(REGISTER_SQL, version.id(), version.kind().name(), version.name(), version.canonicalBody(),
                version.bodySha256(), version.contentKey());
    }

    private RagPipelineException rejected(String which) {
        Counter.builder("rag.budget.rejections").description("Provider calls refused by a durable budget")
                .tag("budget", which).register(meters).increment();
        return new RagPipelineException(RagErrorCode.BUDGET_EXCEEDED,
                "The usage budget is exhausted until 00:00 UTC.");
    }

    private void record(CallKind kind, String model, String priceVersion, long in, long out, BigDecimal cost) {
        String modelTag = PriceTable.MODEL.matcher(model).matches() ? model : "other";
        meters.counter("rag.usage.tokens", "direction", "input", "kind", kind.name(), "model", modelTag).increment(in);
        meters.counter("rag.usage.tokens", "direction", "output", "kind", kind.name(), "model", modelTag).increment(out);
        meters.counter("rag.usage.cost", "model", modelTag, "priceVersion", priceVersion).increment(cost.doubleValue());
    }
}
