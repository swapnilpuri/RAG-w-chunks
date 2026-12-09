package com.rag.learning.demorag.support;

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
 * the {@code test} profile and the {@link HermeticTestProperties} isolation (M1.1-A, TEST-003).
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@Inherited
@SpringBootTest
@ActiveProfiles("test")
@HermeticTestProperties
public @interface HermeticSpringBootTest {
}
