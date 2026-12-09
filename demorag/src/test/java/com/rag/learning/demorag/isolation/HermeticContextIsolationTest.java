package com.rag.learning.demorag.isolation;

import com.rag.learning.demorag.service.EmbeddingService;
import com.rag.learning.demorag.support.HermeticSpringBootTest;
import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.google.genai.GoogleGenAiChatModel;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.core.env.Environment;

import javax.sql.DataSource;
import java.net.URI;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * TEST-003 / SEC-006a / AC-M1.4-04: the demorag application context in the test configuration uses
 * only placeholder credentials, creates no real Google GenAI client, replaces every provider-facing
 * bean with a mock, and never opens a database connection.
 *
 * <p>This is a mocked context test, not a database integration test (database-backed verification is
 * M1.1-B scope).
 */
@HermeticSpringBootTest
class HermeticContextIsolationTest {

    @Autowired
    private ApplicationContext context;

    @Autowired
    private Environment env;

    @Autowired
    private DataSource dataSource;

    @Test
    void testProfileIsActive() {
        assertThat(env.getActiveProfiles()).containsExactly("test");
    }

    @Test
    void onlyPlaceholderCredentialsAreVisible() {
        assertThat(env.getProperty("GOOGLE_API_KEY")).isEqualTo("hermetic-test-dummy-not-a-key");
        assertThat(env.getProperty("spring.ai.google.genai.api-key")).isEqualTo("hermetic-test-dummy-not-a-key");
        assertThat(env.getProperty("embedding.gemini.api-key")).isEqualTo("hermetic-test-dummy-not-a-key");
        assertThat(env.getProperty("spring.datasource.password")).isEqualTo("hermetic-test-disposable-not-a-secret");
    }

    @Test
    void noRealGoogleGenAiClientExists() throws Exception {
        Class<?> genAiClient = Class.forName("com.google.genai.Client");
        assertThat(context.getBeanNamesForType(genAiClient)).isEmpty();
        // Config.primaryChatModel re-exposes the same (mocked) googleGenAiChatModel instance.
        assertThat(context.getBeanNamesForType(GoogleGenAiChatModel.class))
                .containsExactlyInAnyOrder("googleGenAiChatModel", "primaryChatModel");
        assertThat(context.getBean("primaryChatModel")).isSameAs(context.getBean("googleGenAiChatModel"));
    }

    @Test
    void everyProviderFacingBeanIsAMockThatIsNeverCalled() {
        Object[] providerBeans = {
                context.getBean("googleGenAiChatModel"),
                context.getBean(ChatModel.class),
                context.getBean(EmbeddingModel.class),
                context.getBean(VectorStore.class),
                context.getBean(EmbeddingService.class)};
        for (Object bean : providerBeans) {
            assertThat(mockingDetails(bean).isMock()).as(bean.getClass().getName()).isTrue();
        }
        verifyNoInteractions(providerBeans);
        assertThat(URI.create(env.getProperty("embedding.gemini.api-url")).getHost()).isEqualTo("127.0.0.1");
    }

    @Test
    void noDatabaseConnectionIsOpened() {
        assertThat(dataSource).isInstanceOf(HikariDataSource.class);
        HikariDataSource hikari = (HikariDataSource) dataSource;
        assertThat(hikari.getJdbcUrl()).contains("hermetic-test-db.invalid");
        assertThat(hikari.getHikariPoolMXBean())
                .as("the connection pool is never started, so no connection was attempted")
                .isNull();
    }
}
