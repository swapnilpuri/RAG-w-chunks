package com.learning.rag.support;

import org.springframework.context.annotation.Import;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Inherited;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Hermetic (database-free) Spring context tests: the ingestion ownership is the refusing test double, so the
 * context starts without a database and every ingestion write is refused (REV-B2B-03-R1). Part of
 * {@link HermeticSpringBootTest}. Database integration tests that need the real ownership use
 * {@code @SpringBootTest} with {@link HermeticTestProperties} instead.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@Inherited
@Import(HermeticIngestionOwnershipOverride.class)
public @interface HermeticIngestionOwnership {
}
