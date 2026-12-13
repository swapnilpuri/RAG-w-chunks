package com.learning.rag.ingestion;

import com.learning.rag.config.ChunkingProperties;
import com.learning.rag.config.ConfigurationKeyGuard;
import com.learning.rag.config.DatabaseSchemaReadiness;
import com.learning.rag.service.EmbeddingService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

/** Wiring of the ingestion pipeline (Batch 2B). */
@Configuration
@Slf4j
@EnableConfigurationProperties(ChunkingProperties.class)
public class IngestionConfig {

    /**
     * The pipeline's view of the Gemini embedding client (a method reference, so test mocks keep working).
     *
     * <p>M1.4 (FR-MDL-013): cloud embedding calls need the explicit flag
     * {@code rag.ingestion.provider.cloud-enabled=true}; enabling it writes an AUDIT entry. Disabled (the
     * default), every embedding request is refused with {@link ProviderDisabledException} before the client is
     * called, and the file fails with the retryable reason code PROVIDER_DISABLED.
     */
    @Bean
    public TextEmbedder textEmbedder(EmbeddingService embeddingService,
                                     @Value("${rag.ingestion.provider.cloud-enabled:false}") boolean cloudEnabled) {
        if (!cloudEnabled) {
            log.info("Cloud embedding calls are disabled (rag.ingestion.provider.cloud-enabled=false): files fail "
                    + "with PROVIDER_DISABLED and can be retried after enabling");
            return text -> {
                throw new ProviderDisabledException();
            };
        }
        log.warn("AUDIT cloud-provider-usage ENABLED by configuration (rag.ingestion.provider.cloud-enabled=true): "
                + "document chunks are sent to the external embedding provider");
        return embeddingService::generateEmbedding;
    }

    /**
     * The embedding profile of the vectors this service stores (ADR-0005, FR-EMB-004): derived from the
     * embedding configuration, registered in {@code rag_config_version} with the first chunk batch and
     * recorded on every chunk.
     */
    @Bean
    public com.rag.learning.core.registry.ContentAddressedId ingestionEmbeddingProfile(
            com.learning.rag.config.EmbeddingConfig embeddingConfig) {
        // Derived from the configuration, not from the client bean, so it is the same whether or not the
        // client is replaced (tests) and never requires a provider call.
        return com.rag.learning.core.embedding.EmbeddingProfiles.gemini(EmbeddingService.settings(embeddingConfig));
    }

    /**
     * The single-instance ingestion ownership (REV-B2B-03, REV-B2B-03-R1, ADR-0002). Always present: there is
     * no property that disables it, and disabling startup recovery does not affect it. It is acquired while
     * the context starts, after the configuration-key guard and the schema check (when enabled) and before
     * startup recovery and the file route; when another instance owns the database, or the database cannot be
     * reached, the context fails to start (fail closed). Every ingestion write runs on its ownership session.
     * Released when the context closes, after the Camel routes have stopped.
     *
     * <p>Hermetic test contexts (no database) replace this bean definition with a refusing test double from
     * the test infrastructure ({@code @HermeticIngestionOwnership}); production code has no such switch.
     */
    @Bean(destroyMethod = "close")
    public IngestionInstanceLock ingestionInstanceLock(
            ConfigurationKeyGuard configurationKeyGuard,
            ObjectProvider<DatabaseSchemaReadiness> schemaReadiness,
            @Value("${spring.datasource.url}") String url,
            @Value("${spring.datasource.username:#{null}}") String username,
            @Value("${spring.datasource.password:#{null}}") String password,
            @Value("${rag.ingestion.instance-lock.heartbeat-interval:5s}") Duration heartbeatInterval,
            @Value("${rag.ingestion.instance-lock.transaction-timeout:60s}") Duration transactionTimeout) {
        // Ordering only: unknown configuration keys and an unready schema fail startup first.
        schemaReadiness.ifAvailable(readiness -> { });
        IngestionInstanceLock lock = new IngestionInstanceLock(url, username, password, heartbeatInterval, transactionTimeout);
        lock.acquire();
        return lock;
    }
}
