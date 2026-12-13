package com.rag.learning.demorag.trace;

import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Hourly retention purge of execution traces (ADR-0006 §4, NFR-PRV-003). Failures are logged and retried next hour. */
@Component
@Slf4j
public class TracePurgeJob {

    private final TraceRepository repository;
    private final TraceProperties properties;

    public TracePurgeJob(TraceRepository repository, TraceProperties properties) {
        this.repository = repository;
        this.properties = properties;
    }

    @Scheduled(initialDelayString = "PT5M", fixedDelayString = "PT1H")
    public void purge() {
        try {
            int deleted = repository.purge(properties.getRetention());
            if (deleted > 0) {
                log.info("Trace retention: {} trace(s) older than {} purged", deleted, properties.getRetention());
            }
        } catch (RuntimeException e) {
            log.warn("Trace retention purge failed ({}); retried in one hour", e.getClass().getSimpleName());
        }
    }
}
