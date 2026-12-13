package com.learning.rag.ingestion;

import com.learning.rag.DocumentIngestionServiceApplication;
import com.learning.rag.support.HermeticIngestionOwnershipOverride;
import com.learning.rag.support.RefusingIngestionOwnership;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.annotation.Conditional;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.MergedAnnotations;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.stereotype.Component;

import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * REV-B2B-03-R1, part A: a normal runtime cannot ingest without ownership enforcement. No database is used:
 * the production application is started against a closed loopback port (no name resolution, nothing listens),
 * exactly as a service whose database is unreachable.
 *
 * <ul>
 *   <li>The former switch {@code rag.ingestion.instance-lock.enabled} is retired: setting it (to any value)
 *       fails startup as an unknown key, before any connection is opened.</li>
 *   <li>Disabling startup recovery does not disable ownership: the production application still acquires
 *       the ownership lock at startup and fails closed when it cannot, before the file route consumes a file.</li>
 *   <li>The ownership bean is unconditional, the store and recovery refuse to exist without ownership, and the
 *       only bypass (the hermetic test double) is test-only and invisible to component scanning.</li>
 * </ul>
 */
class IngestionOwnershipEnforcementTest {

    /** A closed loopback port: the connection is refused immediately, no name is resolved. */
    private static final String UNREACHABLE_DB = "jdbc:postgresql://127.0.0.1:9/hermetic_no_database?connectTimeout=2";

    @TempDir
    Path dir;

    private Throwable startProductionApplication(String... extra) throws Exception {
        Path input = Files.createDirectories(dir.resolve("input"));
        Files.writeString(input.resolve("must-not-be-consumed.md"), "a file waiting for ingestion");
        List<String> args = new ArrayList<>(List.of(
                "--spring.profiles.active=test",
                "--spring.main.web-application-type=none",
                "--spring.datasource.url=" + UNREACHABLE_DB,
                "--document.polling.enabled=true",
                "--document.input.path=" + input,
                "--document.archive.path=" + dir.resolve("archive"),
                "--document.failure.path=" + dir.resolve("failure"),
                "--document.poll-interval=50",
                "--document.poll-initial-delay=0"));
        args.addAll(Arrays.asList(extra));
        try (var ignored = new SpringApplicationBuilder(DocumentIngestionServiceApplication.class).run(args.toArray(String[]::new))) {
            return null;
        } catch (Throwable t) {
            return t;
        }
    }

    private void assertNoFileWasConsumed() throws Exception {
        assertThat(dir.resolve("input/must-not-be-consumed.md")).exists();
        assertThat(dir.resolve("input/inprogress")).doesNotExist();
        assertThat(dir.resolve("archive")).doesNotExist();
        assertThat(dir.resolve("failure")).doesNotExist();
    }

    private static <T extends Throwable> T inChain(Throwable failure, Class<T> type) {
        for (Throwable t = failure; t != null; t = t.getCause()) {
            if (type.isInstance(t)) {
                return type.cast(t);
            }
        }
        throw new AssertionError("expected " + type.getSimpleName() + " in the failure chain", failure);
    }

    @Test
    void theRetiredDisableSwitchFailsStartupWhateverItsValue() throws Exception {
        for (String value : new String[] {"false", "true"}) {
            Throwable failure = startProductionApplication("--rag.ingestion.instance-lock.enabled=" + value,
                    "--rag.ingestion.recover-on-startup=false");
            assertThat(failure).as("instance-lock.enabled=%s must not start", value).isNotNull();
            assertThat(inChain(failure, IllegalStateException.class))
                    .hasMessageContaining("Unknown configuration key").hasMessageContaining("rag.ingestion.instance-lock.enabled");
            assertNoFileWasConsumed();
        }
    }

    @Test
    void disablingRecoveryDoesNotDisableOwnershipAndAnUnreachableOwnershipFailsStartupBeforeAnyFileIsConsumed() throws Exception {
        Throwable failure = startProductionApplication("--rag.ingestion.recover-on-startup=false");

        assertThat(failure).as("the service must not start without ownership").isNotNull();
        assertThat(inChain(failure, IngestionOwnershipException.class))
                .hasMessageContaining("the ingestion ownership lock could not be acquired");
        assertNoFileWasConsumed();
    }

    @Test
    void theOwnershipBeanIsUnconditionalAndRecoveryIsTheOnlyConditionalIngestionBean() throws Exception {
        Method bean = IngestionConfig.class.getMethod("ingestionInstanceLock", com.learning.rag.config.ConfigurationKeyGuard.class,
                org.springframework.beans.factory.ObjectProvider.class, String.class, String.class, String.class,
                java.time.Duration.class, java.time.Duration.class);
        assertThat(MergedAnnotations.from(bean).isPresent(Conditional.class)).as("no condition on the ownership bean").isFalse();
        assertThat(MergedAnnotations.from(IngestionConfig.class).isPresent(Conditional.class)).isFalse();
        assertThat(IngestionRecovery.class.getAnnotation(ConditionalOnProperty.class).name())
                .containsExactly("rag.ingestion.recover-on-startup");
        assertThat(Stream.of(JdbcIngestionStore.class, IngestionPipeline.class, IngestionInstanceLock.class)
                .filter(c -> MergedAnnotations.from(c).isPresent(Conditional.class))).isEmpty();
    }

    @Test
    void theStoreAndRecoveryCannotBeCreatedWithoutOwnership() {
        JdbcTemplate jdbc = new JdbcTemplate(new DriverManagerDataSource(UNREACHABLE_DB));
        assertThatThrownBy(() -> new JdbcIngestionStore(jdbc, new DataSourceTransactionManager(jdbc.getDataSource()), null,
                TestEmbeddingProfiles.SYNTHETIC))
                .isInstanceOf(NullPointerException.class).hasMessageContaining("ingestion ownership is mandatory");
        assertThatThrownBy(() -> new IngestionRecovery(new InMemoryIngestionStore(), null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void aStoreWithoutOwnershipRefusesEveryWriteWithoutTouchingTheDatabase() {
        // The pool points at a closed port: any database access would fail with a connection error instead.
        JdbcTemplate jdbc = new JdbcTemplate(new DriverManagerDataSource(UNREACHABLE_DB));
        JdbcIngestionStore store = new JdbcIngestionStore(jdbc, new DataSourceTransactionManager(jdbc.getDataSource()),
                new RefusingIngestionOwnership(), TestEmbeddingProfiles.SYNTHETIC);
        List<Runnable> writes = List.of(
                store::requireOwnership,
                () -> store.startJob("c", "f.md", "md"),
                () -> store.recordHash("j", "h"),
                () -> store.createPendingDocument("f.md", "md", "h", "{}"),
                () -> store.insertChunks("d", List.of(new IngestionStore.ChunkRow(0, "t", new float[] {1f}, 1, null))),
                () -> store.publishAndComplete("j", "d", 1, "{}"),
                () -> store.discardPending("d"),
                () -> store.completeAsDuplicate("j", "d"),
                () -> store.failJob("j", IngestionFailureClass.INTERNAL_ERROR, "m", null),
                store::recoverInterrupted);
        for (Runnable write : writes) {
            assertThatThrownBy(write::run).isInstanceOf(IngestionOwnershipException.class);
        }
    }

    @Test
    void theOnlyOwnershipBypassIsTestOnlyAndNeverComponentScanned() {
        for (Class<?> c : List.of(RefusingIngestionOwnership.class, HermeticIngestionOwnershipOverride.class)) {
            assertThat(MergedAnnotations.from(c).isPresent(Component.class)).as(c.getSimpleName()).isFalse();
            assertThat(MergedAnnotations.from(c).isPresent(Configuration.class)).as(c.getSimpleName()).isFalse();
            assertThat(c.getProtectionDomain().getCodeSource().getLocation().getPath())
                    .as("%s lives in the test classes only", c.getSimpleName()).contains("test-classes");
        }
        assertThat(IngestionOwnership.class.getProtectionDomain().getCodeSource().getLocation().getPath())
                .doesNotContain("test-classes");
    }
}
