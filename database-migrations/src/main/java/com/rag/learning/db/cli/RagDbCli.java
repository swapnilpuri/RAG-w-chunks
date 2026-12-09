package com.rag.learning.db.cli;

import com.rag.learning.db.conformance.ConformanceMode;
import com.rag.learning.db.conformance.ConformanceReport;
import com.rag.learning.db.conformance.SchemaConformanceChecker;
import com.rag.learning.db.contract.SchemaContract;
import com.rag.learning.db.verify.BackupManifest;
import com.rag.learning.db.verify.LogicalChecksum;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.CoreErrorCode;
import org.flywaydb.core.api.MigrationInfo;
import org.flywaydb.core.api.output.ValidateOutput;
import org.flywaydb.core.api.output.ValidateResult;

import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The explicit, independently executable migration command line (M1.1-B HD-04, M1.1-D AC-M1.1-03).
 *
 * <pre>
 * java -jar database-migrations/target/database-migrations-0.0.1-SNAPSHOT-cli.jar COMMAND [options]
 *
 * Connection (every command):
 *   --url URL            JDBC URL, or env RAG_DB_URL (no default: the target is always explicit)
 *   --user USER          default rag_migrator, or env RAG_DB_USER
 *   password             env RAG_DB_PASSWORD only (never a command-line argument), required
 *
 * Read-only commands:
 *   info                       Flyway migration status and catalog facts
 *   validate                   Flyway validation (checksums, pending, failed) plus full catalog conformance
 *   conformance [--mode structure|adoption|full]   catalog conformance (default full)
 *   checksum                   row counts and logical content checksums
 *   verify-restore --restored-url URL --backup-file FILE --manifest FILE
 *                              compare the source (--url) with a restored copy and write a backup manifest;
 *                              restored-database credentials: --restored-user / env RAG_RESTORED_DB_PASSWORD
 *
 * Commands that change the database (all require --expected-database and pass the target guard):
 *   migrate --expected-database NAME
 *   adopt --expected-database NAME --backup-manifest FILE --backup-file FILE
 *   recover-v2 --expected-database NAME --confirm-drop-invalid-index document_chunks_embedding_halfvec_cosine_idx
 *
 * Exit status: 0 success, 1 error, 2 usage, 3 refused or not conforming (nothing changed), 4 validation failed.
 * </pre>
 * There is no clean, undo, baseline-on-migrate or unguarded repair command.
 */
public final class RagDbCli {

    public static final int OK = 0;
    public static final int ERROR = 1;
    public static final int USAGE = 2;
    public static final int REFUSED = 3;
    public static final int INVALID = 4;

    private final Map<String, String> options;
    private final Map<String, String> env;
    private final PrintStream out;

    private RagDbCli(Map<String, String> options, Map<String, String> env, PrintStream out) {
        this.options = options;
        this.env = env;
        this.out = out;
    }

    public static void main(String[] args) {
        System.exit(run(args, System.getenv(), System.out));
    }

    /** Programmatic entry point (used by the tests); returns the exit status. */
    public static int run(String[] args, Map<String, String> env, PrintStream out) {
        if (args.length == 0 || args[0].startsWith("-")) {
            out.println("usage: COMMAND [--option value ...]; commands: info validate conformance checksum "
                    + "verify-restore migrate adopt recover-v2 (see RagDbCli javadoc / docs/database/README.md)");
            return USAGE;
        }
        Map<String, String> options = new HashMap<>();
        for (int i = 1; i < args.length; i++) {
            if (!args[i].startsWith("--") || i + 1 >= args.length) {
                out.println("usage error: options are '--name value' pairs, got '" + args[i] + "'");
                return USAGE;
            }
            options.put(args[i].substring(2), args[++i]);
        }
        RagDbCli cli = new RagDbCli(options, env, out);
        try {
            return switch (args[0]) {
                case "info" -> cli.info();
                case "validate" -> cli.validate();
                case "conformance" -> cli.conformance();
                case "checksum" -> cli.checksum();
                case "verify-restore" -> cli.verifyRestore();
                case "migrate" -> cli.migrate();
                case "adopt" -> cli.adopt();
                case "recover-v2" -> cli.recoverV2();
                default -> {
                    out.println("unknown command: " + args[0]);
                    yield USAGE;
                }
            };
        } catch (TargetGuard.RefusedException e) {
            out.println("REFUSED: " + e.getMessage());
            return REFUSED;
        } catch (IllegalArgumentException e) {
            out.println("usage error: " + e.getMessage());
            return USAGE;
        } catch (Exception e) {
            out.println("ERROR: " + e.getClass().getSimpleName() + ": " + e.getMessage());
            return ERROR;
        }
    }

    // ------------------------------------------------------------------ connection

    private String url() {
        String url = options.getOrDefault("url", env.get("RAG_DB_URL"));
        if (url == null || url.isBlank()) {
            throw new IllegalArgumentException("--url or RAG_DB_URL is required (there is no default target)");
        }
        return url;
    }

    private String user() {
        return options.getOrDefault("user", env.getOrDefault("RAG_DB_USER", SchemaContract.ROLE_MIGRATOR));
    }

    private String password() {
        String password = env.get("RAG_DB_PASSWORD");
        if (password == null || password.isEmpty()) {
            throw new IllegalArgumentException("RAG_DB_PASSWORD must be set in the environment");
        }
        return password;
    }

    private Connection connect() throws SQLException {
        return DriverManager.getConnection(url(), user(), password());
    }

    private Flyway flyway() {
        return RagFlyway.load(url(), user(), password());
    }

    /** Assumes the schema owner role when the user may, so the history can be read. */
    private static void assumeOwnerIfPossible(Connection c) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT pg_has_role(current_user, ?, 'SET')")) {
            ps.setString(1, SchemaContract.ROLE_SCHEMA_OWNER);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next() && rs.getBoolean(1)) {
                    try (Statement s = c.createStatement()) {
                        s.execute("SET ROLE " + SchemaContract.ROLE_SCHEMA_OWNER);
                    }
                }
            }
        } catch (SQLException e) {
            // role absent (e.g. a database that was never bootstrapped): stay as the connected user
        }
    }

    private ConformanceReport conformance(ConformanceMode mode) throws SQLException {
        try (Connection c = connect()) {
            if (mode == ConformanceMode.FULL) {
                assumeOwnerIfPossible(c);
            }
            return SchemaConformanceChecker.check(c, mode);
        }
    }

    // ------------------------------------------------------------------ read-only commands

    private int info() throws SQLException {
        try (Connection c = connect()) {
            TargetGuard.Target t = TargetGuard.inspect(c);
            out.println("target: database=" + t.database() + " user=" + t.user() + " server=" + t.serverVersion()
                    + " marker=" + t.marker() + " history=" + t.historyPresent());
        }
        for (MigrationInfo mi : flyway().info().all()) {
            out.printf("  %-5s %-45s %-10s %s%n", mi.getVersion(), mi.getDescription(), mi.getState().getDisplayName(),
                    mi.getChecksum());
        }
        return OK;
    }

    private int validate() throws SQLException {
        ValidateResult result = flyway().validateWithResult();
        for (ValidateOutput o : result.invalidMigrations) {
            out.println("  flyway: version " + o.version + " " + o.errorDetails.errorCode + ": " + o.errorDetails.errorMessage);
        }
        out.println("flyway validation: " + (result.validationSuccessful ? "OK" : "FAILED"));
        ConformanceReport report = conformance(ConformanceMode.FULL);
        out.print(report.describe());
        return result.validationSuccessful && report.conforms() ? OK : INVALID;
    }

    private int conformance() throws SQLException {
        ConformanceMode mode = switch (options.getOrDefault("mode", "full")) {
            case "structure" -> ConformanceMode.ADOPTION_V1_STRUCTURE;
            case "adoption" -> ConformanceMode.ADOPTION_V1;
            case "full" -> ConformanceMode.FULL;
            default -> throw new IllegalArgumentException("--mode must be structure, adoption or full");
        };
        ConformanceReport report = conformance(mode);
        out.print(report.describe());
        return report.conforms() ? OK : REFUSED;
    }

    private int checksum() throws SQLException {
        try (Connection c = connect()) {
            LogicalChecksum.DatabaseChecksum sum = LogicalChecksum.compute(c);
            out.println("database=" + sum.database());
            sum.asProperties().forEach((k, v) -> out.println(k + "=" + v));
        }
        return OK;
    }

    private int verifyRestore() throws Exception {
        String restoredUrl = required("restored-url");
        Path backupFile = Path.of(required("backup-file"));
        Path manifestFile = Path.of(required("manifest"));
        if (!Files.isRegularFile(backupFile)) {
            throw new IllegalArgumentException("backup file not found: " + backupFile);
        }
        String restoredPassword = env.get("RAG_RESTORED_DB_PASSWORD");
        if (restoredPassword == null || restoredPassword.isEmpty()) {
            throw new IllegalArgumentException("RAG_RESTORED_DB_PASSWORD must be set in the environment");
        }
        LogicalChecksum.DatabaseChecksum source;
        LogicalChecksum.DatabaseChecksum restored;
        try (Connection c = connect()) {
            source = LogicalChecksum.compute(c);
        }
        try (Connection c = DriverManager.getConnection(restoredUrl, options.getOrDefault("restored-user", user()), restoredPassword)) {
            restored = LogicalChecksum.compute(c);
            if (restored.database().equals(source.database()) && restoredUrl.equals(url())) {
                throw new IllegalArgumentException("the restored database must be a separate database");
            }
        }
        BackupManifest manifest = BackupManifest.of(source, restored, backupFile);
        manifest.write(manifestFile);
        source.differences(restored).forEach(d -> out.println("  difference " + d));
        out.println("restore verification: " + manifest.get("verification") + " (manifest " + manifestFile + ")");
        return manifest.passed() ? OK : INVALID;
    }

    // ------------------------------------------------------------------ commands that change the database

    private int migrate() throws Exception {
        try (Connection c = connect()) {
            TargetGuard.Target t = TargetGuard.requireMutableTarget(c, required("expected-database"));
            if (!t.historyPresent() && t.applicationTablesPresent()) {
                throw new TargetGuard.RefusedException("database '" + t.database() + "' already contains application "
                        + "tables but no migration history. It is never baselined automatically: run "
                        + "'conformance --mode structure', take and verify a backup, then use 'adopt'.");
            }
        }
        Flyway flyway = flyway();
        var result = flyway.migrate();
        out.println("migrate: " + result.migrationsExecuted + " migration(s) executed, schema version "
                + currentVersion(flyway));
        return postMigrationConformance();
    }

    private static String currentVersion(Flyway flyway) {
        MigrationInfo current = flyway.info().current();
        return current == null || current.getVersion() == null ? "none" : current.getVersion().getVersion();
    }

    private int postMigrationConformance() throws SQLException {
        ConformanceReport report = conformance(ConformanceMode.FULL);
        out.print(report.describe());
        return report.conforms() ? OK : INVALID;
    }

    private int adopt() throws Exception {
        Path manifestFile = Path.of(required("backup-manifest"));
        Path backupFile = Path.of(required("backup-file"));
        LogicalChecksum.DatabaseChecksum before;
        try (Connection c = connect()) {
            TargetGuard.Target t = TargetGuard.requireMutableTarget(c, required("expected-database"));
            if (t.historyPresent()) {
                throw new TargetGuard.RefusedException("database already has migration history; use 'migrate'");
            }
            ConformanceReport report = SchemaConformanceChecker.check(c, ConformanceMode.ADOPTION_V1);
            out.print(report.describe());
            if (!report.conforms()) {
                throw new TargetGuard.RefusedException("the database does not conform to V1 (" + report.issueCodes()
                        + "); nothing was changed");
            }
            if (!Files.isRegularFile(manifestFile) || !Files.isRegularFile(backupFile)) {
                throw new TargetGuard.RefusedException("a verified backup manifest and its backup file are required");
            }
            BackupManifest manifest = BackupManifest.read(manifestFile);
            if (!manifest.passed()) {
                throw new TargetGuard.RefusedException("the backup restore verification did not pass; adoption is blocked");
            }
            if (!t.database().equals(manifest.get("database"))) {
                throw new TargetGuard.RefusedException("the backup manifest belongs to database '" + manifest.get("database") + "'");
            }
            if (!BackupManifest.sha256(backupFile).equals(manifest.get("backup_sha256"))) {
                throw new TargetGuard.RefusedException("the backup file does not match the manifest (SHA-256 differs)");
            }
            before = ownerChecksum(c);
            if (!before.asProperties().equals(manifest.checksums())) {
                throw new TargetGuard.RefusedException("the database changed since the verified backup (checksums differ); "
                        + "take and verify a new backup");
            }
        }
        Flyway flyway = RagFlyway.configure(url(), user(), password())
                .baselineVersion(SchemaContract.ADOPTION_BASELINE_VERSION)
                .baselineDescription("explicit adoption of a V1-conformant existing schema")
                .load();
        flyway.baseline();
        out.println("adopt: baselined at version " + SchemaContract.ADOPTION_BASELINE_VERSION);
        Flyway migrating = flyway();
        var result = migrating.migrate();
        out.println("adopt: " + result.migrationsExecuted + " migration(s) executed, schema version " + currentVersion(migrating));
        try (Connection c = connect()) {
            List<String> diffs = before.differences(ownerChecksum(c));
            if (!diffs.isEmpty()) {
                diffs.forEach(d -> out.println("  data difference " + d));
                out.println("adopt: DATA CHANGED during adoption; restore from the verified backup");
                return ERROR;
            }
            out.println("adopt: row counts and content checksums unchanged");
        }
        return postMigrationConformance();
    }

    /**
     * Logical checksum read as the schema owner: the migrator itself holds no table privileges, it only
     * may assume the owner role (the same role the migrations run as).
     */
    private static LogicalChecksum.DatabaseChecksum ownerChecksum(Connection c) throws SQLException {
        try (Statement s = c.createStatement()) {
            s.execute("SET ROLE " + SchemaContract.ROLE_SCHEMA_OWNER);
        }
        try {
            return LogicalChecksum.compute(c);
        } finally {
            try (Statement s = c.createStatement()) {
                s.execute("RESET ROLE");
            }
        }
    }

    private int recoverV2() throws Exception {
        String confirm = required("confirm-drop-invalid-index");
        if (!SchemaContract.ANN_INDEX.equals(confirm)) {
            throw new IllegalArgumentException("--confirm-drop-invalid-index must name " + SchemaContract.ANN_INDEX);
        }
        try (Connection c = connect()) {
            TargetGuard.requireMutableTarget(c, required("expected-database"));
        }
        Flyway flyway = flyway();
        ValidateResult validation = flyway.validateWithResult();
        boolean v2Failed = false;
        for (ValidateOutput o : validation.invalidMigrations) {
            boolean isFailedV2 = "2".equals(o.version) && o.errorDetails.errorCode == CoreErrorCode.FAILED_VERSIONED_MIGRATION;
            if (!isFailedV2) {
                throw new TargetGuard.RefusedException("recover-v2 handles only a failed V2; Flyway also reports version "
                        + o.version + " " + o.errorDetails.errorCode + ". Investigate manually; nothing was changed.");
            }
            v2Failed = true;
        }
        if (!v2Failed) {
            throw new TargetGuard.RefusedException("Flyway does not report a failed V2; nothing to recover");
        }
        try (Connection c = connect()) {
            try (Statement s = c.createStatement()) {
                s.execute("SET ROLE " + SchemaContract.ROLE_SCHEMA_OWNER);
            }
            String state;
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT i.indisvalid, i.indisready, pg_get_indexdef(i.indexrelid) FROM pg_index i "
                            + "WHERE i.indexrelid = to_regclass(?)")) {
                ps.setString(1, "public." + SchemaContract.ANN_INDEX);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) {
                        state = "absent";
                    } else {
                        if (rs.getBoolean(1)) {
                            throw new TargetGuard.RefusedException("index " + SchemaContract.ANN_INDEX + " is VALID although V2 "
                                    + "is recorded as failed: inconsistent state, investigate manually; nothing was changed");
                        }
                        if (!SchemaContract.ANN_INDEX_DEFINITION.equals(rs.getString(3))) {
                            throw new TargetGuard.RefusedException("index " + SchemaContract.ANN_INDEX + " has an unexpected "
                                    + "definition; it is not dropped automatically: " + rs.getString(3));
                        }
                        state = "invalid (indisvalid=false, indisready=" + rs.getBoolean(2) + ")";
                    }
                }
            }
            out.println("recover-v2: inspection: V2 recorded as failed; index " + SchemaContract.ANN_INDEX + " " + state);
            if (!"absent".equals(state)) {
                try (Statement s = c.createStatement()) {
                    s.execute("DROP INDEX CONCURRENTLY public." + SchemaContract.ANN_INDEX);
                }
                out.println("recover-v2: dropped the positively identified invalid index (no table data touched)");
            }
        }
        flyway.repair();
        out.println("recover-v2: removed the failed V2 entry from the migration history. Run 'migrate' to retry V2.");
        return OK;
    }

    private String required(String name) {
        String value = options.get(name);
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("--" + name + " is required");
        }
        return value;
    }
}
