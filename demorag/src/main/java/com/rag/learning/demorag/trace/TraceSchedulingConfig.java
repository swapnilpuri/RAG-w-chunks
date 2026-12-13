package com.rag.learning.demorag.trace;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Enables the scheduled trace retention purge. */
@Configuration
@EnableScheduling
public class TraceSchedulingConfig {
}
