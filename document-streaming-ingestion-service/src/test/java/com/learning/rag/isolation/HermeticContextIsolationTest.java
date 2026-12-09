package com.learning.rag.isolation;

import com.learning.rag.service.EmbeddingService;
import com.learning.rag.support.HermeticSpringBootTest;
import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;

import javax.sql.DataSource;
import java.net.URI;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * TEST-003 / SEC-006a / AC-M1.4-04: the ingestion application context in the test configuration
 * uses only placeholder credentials, a mocked provider client, a datasource that is never opened, and
 * never touches input, archive or failure directories.
 *
 * <p>This is a mocked context test, not a database integration test (database-backed verification is
 * M1.1-B scope).
 */
@HermeticSpringBootTest
class HermeticContextIsolationTest {

    @Autowired
    private Environment env;

    @Autowired
    private DataSource dataSource;

    @Autowired
    private EmbeddingService embeddingService;

    @Test
    void testProfileIsActive() {
        assertThat(env.getActiveProfiles()).containsExactly("test");
    }

    @Test
    void onlyPlaceholderCredentialsAreVisible() {
        assertThat(env.getProperty("GOOGLE_API_KEY")).isEqualTo("hermetic-test-dummy-not-a-key");
        assertThat(env.getProperty("embedding.gemini.api-key")).isEqualTo("hermetic-test-dummy-not-a-key");
        assertThat(env.getProperty("DB_PASSWORD")).isEqualTo("hermetic-test-disposable-not-a-secret");
        assertThat(env.getProperty("spring.datasource.password")).isEqualTo("hermetic-test-disposable-not-a-secret");
    }

    @Test
    void customProviderClientIsAMockThatIsNeverCalled() {
        assertThat(mockingDetails(embeddingService).isMock()).isTrue();
        verifyNoInteractions(embeddingService);
        assertThat(URI.create(env.getProperty("embedding.gemini.api-url")).getHost()).isEqualTo("127.0.0.1");
        assertThat(env.getProperty("embedding.gemini.max-retries")).isEqualTo("0");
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

    @Test
    void filePollingIsDisabledAndNoWorkspaceDirectoryIsCreated() {
        assertThat(env.getProperty("document.polling.enabled")).isEqualTo("false");
        for (String key : new String[] {"document.input.path", "document.archive.path", "document.failure.path"}) {
            assertThat(Path.of(env.getProperty(key))).as(key).doesNotExist();
        }
        for (String dir : new String[] {"input", "archive", "failure"}) {
            assertThat(Path.of(dir)).as("./" + dir + " relative to the test working directory").doesNotExist();
        }
        String workDir = System.getProperty("hermetic.test.workdir");
        if (workDir != null) {
            assertThat(Path.of("").toAbsolutePath().normalize())
                    .isEqualTo(Path.of(workDir).toAbsolutePath().normalize());
        }
    }
}
