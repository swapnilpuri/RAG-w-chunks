package com.rag.learning.demorag.support;

import com.rag.learning.demorag.service.EmbeddingService;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.google.genai.GoogleGenAiChatModel;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.context.annotation.Import;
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
 *       reach the context. That file also excludes the Google GenAI auto-configurations.</li>
 *   <li>Replaces every provider-facing bean with a Mockito mock: the Gemini chat model (by its bean
 *       name, which {@code Config} qualifies), the Spring AI {@link EmbeddingModel}, the
 *       {@link VectorStore} (so no vector-store read or write can reach a database) and the custom
 *       {@link EmbeddingService}.</li>
 *   <li>With the placeholder datasource, keeps execution traces and audit events in memory
 *       ({@link HermeticPersistenceOverride}),
 *       so no context opens a database connection; database integration tests keep the JDBC store.</li>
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
@MockitoBean(name = "googleGenAiChatModel", types = GoogleGenAiChatModel.class)
@MockitoBean(types = {EmbeddingModel.class, VectorStore.class, EmbeddingService.class})
@Import(HermeticPersistenceOverride.class)
public @interface HermeticTestProperties {
}
