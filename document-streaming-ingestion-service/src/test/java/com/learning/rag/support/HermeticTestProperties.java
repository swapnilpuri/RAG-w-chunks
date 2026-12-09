package com.learning.rag.support;

import com.learning.rag.service.EmbeddingService;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Inherited;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Hermetic isolation for any Spring application-context test, independent of the active profile
 * (M1.1-A, TEST-003 / SEC-006a / AC-M1.4-04).
 *
 * <ul>
 *   <li>Loads {@code application-test.properties} through {@link TestPropertySource}, which takes
 *       precedence over OS environment variables, so real credentials in the environment cannot
 *       reach the context.</li>
 *   <li>Replaces the custom Gemini {@link EmbeddingService} with a Mockito mock, so no real
 *       provider client is used.</li>
 * </ul>
 *
 * Every {@code @SpringBootTest} in this module must carry this annotation, directly or through
 * {@link HermeticSpringBootTest}; {@code HermeticTestCoverageTest} enforces that.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@Inherited
@TestPropertySource(locations = "classpath:application-test.properties")
@MockitoBean(types = EmbeddingService.class)
public @interface HermeticTestProperties {
}
