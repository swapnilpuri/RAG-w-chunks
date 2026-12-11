package com.learning.rag.support;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Inherited;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * The default way to write a Spring Boot context test in this module: {@link SpringBootTest} with
 * the {@code test} profile, the {@link HermeticTestProperties} isolation (M1.1-A, TEST-003) and the
 * refusing ingestion ownership ({@link HermeticIngestionOwnership}, REV-B2B-03-R1; no database).
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@Inherited
@SpringBootTest
@ActiveProfiles("test")
@HermeticTestProperties
@HermeticIngestionOwnership
public @interface HermeticSpringBootTest {
}
