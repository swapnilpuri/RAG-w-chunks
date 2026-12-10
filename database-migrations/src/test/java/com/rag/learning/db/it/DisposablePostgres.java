package com.rag.learning.db.it;

import com.rag.learning.db.cli.RagDbCli;
import com.rag.learning.db.contract.SchemaContract;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * Access to the disposable PostgreSQL fixture servers of the database integration-test lane
 * (M1.1-B, scripts/ci/run-db-integration-tests.sh).
 *
 * <p>The servers are throwaway containers on an internal Docker network created for one test run. They
 * are addressed by IP literal only, so the JVM hostname-resolution guard of the ordinary test lane can
 * stay in force. Credentials are generated per run and passed in the environment; none is a repository
 * secret. A missing server FAILS the test: a required database suite never silently skips.
 *
 * <p>Databases created here are named {@code it_<purpose>_<random>} and dropped only by name from the
 * set this class created ({@link #dropCreatedDatabases()}); nothing else is ever dropped.
 */
public final class DisposablePostgres {

    /** Which fixture server. */
    public enum Server {
        /** Pinned pgvector/pgvector:1.0.0-pg17 (approved baseline). */
        PG17("RAG_IT_DB_HOST", "RAG_IT_DB_PORT", "RAG_IT_ADMIN_USER", "RAG_IT_ADMIN_PASSWORD"),
        /** Pinned historical ankane/pgvector:v0.5.1 (PostgreSQL 15, pgvector 0.5.1), legacy V0a fixtures only. */
        LEGACY_PG15("RAG_IT_LEGACY_DB_HOST", "RAG_IT_LEGACY_DB_PORT", "RAG_IT_LEGACY_ADMIN_USER", "RAG_IT_LEGACY_ADMIN_PASSWORD");

        final String hostVar;
        final String portVar;
        final String userVar;
        final String passwordVar;

        Server(String hostVar, String portVar, String userVar, String passwordVar) {
            this.hostVar = hostVar;
            this.portVar = portVar;
            this.userVar = userVar;
            this.passwordVar = passwordVar;
        }
    }

    private static final Pattern IP_LITERAL = Pattern.compile("^[0-9]{1,3}(\\.[0-9]{1,3}){3}$");
    private static final Pattern SAFE_NAME = Pattern.compile("^it_[a-z0-9_]{1,50}$");
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Map<String, String> ROLE_PASSWORDS = new ConcurrentHashMap<>();
    private static final Map<String, Server> CREATED = new ConcurrentHashMap<>();

    private DisposablePostgres() {
    }

    /** Fails (never skips) when the fixture server is not configured. */
    public static void require(Server server) {
        String host = System.getenv(server.hostVar);
        if (host == null || host.isBlank() || System.getenv(server.passwordVar) == null) {
            throw new IllegalStateException("Database integration tests need the disposable fixture server " + server
                    + " (" + server.hostVar + "/" + server.passwordVar + "). Run them through "
                    + "scripts/ci/run-db-integration-tests.sh; they must never be skipped silently.");
        }
        if (!IP_LITERAL.matcher(host).matches()) {
            throw new IllegalStateException(server.hostVar + " must be an IP literal on the disposable internal network");
        }
    }

    public static String host(Server server) {
        require(server);
        return System.getenv(server.hostVar);
    }

    public static int port(Server server) {
        String port = System.getenv(server.portVar);
        return port == null || port.isBlank() ? 5432 : Integer.parseInt(port);
    }

    public static String url(Server server, String database) {
        return "jdbc:postgresql://" + host(server) + ":" + port(server) + "/" + database
                + "?connectTimeout=10&socketTimeout=600&ApplicationName=rag-db-it";
    }

    public static String adminUser(Server server) {
        String user = System.getenv(server.userVar);
        return user == null || user.isBlank() ? "rag_it_admin" : user;
    }

    public static Connection admin(Server server, String database) throws SQLException {
        require(server);
        return DriverManager.getConnection(url(server, database), adminUser(server), System.getenv(server.passwordVar));
    }

    public static String adminDatabase(Server server) {
        return adminUser(server);
    }

    /** Creates a new empty database on the fixture server; the name is unique to this run. */
    public static String createDatabase(Server server, String purpose) throws SQLException {
        String name = ("it_" + purpose + "_" + Long.toString(RANDOM.nextLong() & Long.MAX_VALUE, 36))
                .toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_]", "_");
        if (name.length() > 60) {
            name = name.substring(0, 60);
        }
        createNamedDatabase(server, name);
        return name;
    }

    /** Creates a database with an exact (safe, it_-prefixed or explicitly listed) name. */
    public static void createNamedDatabase(Server server, String name) throws SQLException {
        if (!SAFE_NAME.matcher(name).matches() && !"rag_db".equals(name)) {
            throw new IllegalArgumentException("unsafe test database name: " + name);
        }
        try (Connection c = admin(server, adminDatabase(server)); Statement s = c.createStatement()) {
            s.execute("CREATE DATABASE " + name);
        }
        CREATED.put(name, server);
    }

    /** Drops only the databases this class created in this JVM. */
    public static void dropCreatedDatabases() throws SQLException {
        for (Map.Entry<String, Server> e : CREATED.entrySet()) {
            try (Connection c = admin(e.getValue(), adminDatabase(e.getValue())); Statement s = c.createStatement()) {
                s.execute("DROP DATABASE IF EXISTS " + e.getKey() + " WITH (FORCE)");
            }
            CREATED.remove(e.getKey());
        }
    }

    /** Runs the administrator bootstrap and sets this run's login passwords for the three login roles. */
    public static void bootstrap(String database) throws SQLException, IOException {
        try (Connection c = admin(Server.PG17, database); Statement s = c.createStatement()) {
            s.execute(resource(SchemaContract.BOOTSTRAP_SCRIPT));
            for (String role : List.of(SchemaContract.ROLE_MIGRATOR, SchemaContract.ROLE_INGEST, SchemaContract.ROLE_READER)) {
                s.execute("ALTER ROLE " + role + " PASSWORD '" + rolePassword(role) + "'");
            }
        }
    }

    /** This run's generated password of a login role (alphanumeric, never a repository secret). */
    public static String rolePassword(String role) {
        return ROLE_PASSWORDS.computeIfAbsent(role, r -> {
            StringBuilder sb = new StringBuilder("it");
            String alphabet = "abcdefghijkmnpqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ23456789";
            for (int i = 0; i < 32; i++) {
                sb.append(alphabet.charAt(RANDOM.nextInt(alphabet.length())));
            }
            return sb.toString();
        });
    }

    public static Connection connect(String database, String role) throws SQLException {
        return DriverManager.getConnection(url(Server.PG17, database), role, rolePassword(role));
    }

    /** Result of a command-line invocation. */
    public record CliResult(int exitCode, String output) {
    }

    /** Runs the migration command line in-process as the given role against a PG17 test database. */
    public static CliResult cli(String database, String role, String... args) {
        Map<String, String> env = new HashMap<>();
        env.put("RAG_DB_URL", url(Server.PG17, database));
        env.put("RAG_DB_USER", role);
        env.put("RAG_DB_PASSWORD", rolePassword(role));
        return cliWithEnv(env, args);
    }

    public static CliResult cliWithEnv(Map<String, String> env, String... args) {
        return cliWithEnv(env, RagDbCli.NO_OBSERVER, args);
    }

    /** Runs the command line with a phase observer (concurrency tests). */
    public static CliResult cliWithEnv(Map<String, String> env, RagDbCli.PhaseObserver observer, String... args) {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        int code;
        try (PrintStream out = new PrintStream(buffer, true, StandardCharsets.UTF_8)) {
            code = RagDbCli.run(args, env, out, observer);
        }
        String output = buffer.toString(StandardCharsets.UTF_8);
        System.out.println("[rag-db-cli " + String.join(" ", args) + "] exit=" + code + "\n" + output);
        return new CliResult(code, output);
    }

    /** Creates, bootstraps and migrates a fresh database; returns its name. */
    public static String freshMigratedDatabase(String purpose) throws Exception {
        String db = createDatabase(Server.PG17, purpose);
        bootstrap(db);
        CliResult result = cli(db, SchemaContract.ROLE_MIGRATOR, "migrate", "--expected-database", db);
        if (result.exitCode() != RagDbCli.OK) {
            throw new IllegalStateException("fresh migration failed: " + result.output());
        }
        return db;
    }

    public static Set<String> createdDatabases() {
        return Set.copyOf(CREATED.keySet());
    }

    /**
     * Catalog snapshot (relations and owners, index definitions, extensions, the four roles, database
     * owner and marker, public schema ACL, migration history) used to prove that something changed no
     * schema object. Read as the fixture administrator.
     */
    public static List<String> catalogSnapshot(Server server, String db) throws SQLException {
        List<String> rows = new ArrayList<>();
        try (Connection c = DisposablePostgres.admin(server, db); Statement s = c.createStatement()) {
            for (String q : List.of(
                    "SELECT 'rel ' || c.relname || ' ' || c.relkind::text || ' ' || pg_get_userbyid(c.relowner) FROM pg_class c "
                            + "WHERE c.relnamespace = 'public'::regnamespace ORDER BY 1",
                    "SELECT 'idx ' || pg_get_indexdef(i.indexrelid) || ' valid=' || i.indisvalid FROM pg_index i "
                            + "JOIN pg_class c ON c.oid = i.indexrelid WHERE c.relnamespace = 'public'::regnamespace ORDER BY 1",
                    "SELECT 'ext ' || extname || ' ' || extversion FROM pg_extension ORDER BY 1",
                    "SELECT 'role ' || rolname FROM pg_roles WHERE rolname IN "
                            + "('rag_schema_owner', 'rag_migrator', 'rag_ingest', 'rag_reader') ORDER BY 1",
                    "SELECT 'db ' || datname || ' ' || pg_get_userbyid(datdba) || ' ' "
                            + "|| coalesce(shobj_description(oid, 'pg_database'), '<no comment>') "
                            + "FROM pg_database WHERE datname = current_database()",
                    "SELECT 'nsp ' || nspname || ' ' || pg_get_userbyid(nspowner) || ' ' || coalesce(nspacl::text, '<default>') "
                            + "FROM pg_namespace WHERE nspname = 'public'",
                    "SELECT 'col ' || c.relname || '.' || a.attname || ' ' || format_type(a.atttypid, a.atttypmod) "
                            + "|| ' ' || a.attnotnull FROM pg_attribute a JOIN pg_class c ON c.oid = a.attrelid "
                            + "WHERE c.relnamespace = 'public'::regnamespace AND a.attnum > 0 AND NOT a.attisdropped ORDER BY 1")) {
                try (ResultSet rs = s.executeQuery(q)) {
                    while (rs.next()) {
                        rows.add(rs.getString(1));
                    }
                }
            }
            boolean history;
            try (ResultSet rs = s.executeQuery("SELECT to_regclass('public.flyway_schema_history') IS NOT NULL")) {
                rs.next();
                history = rs.getBoolean(1);
            }
            if (history) {
                try (ResultSet rs = s.executeQuery("SELECT 'history ' || string_agg(coalesce(version, '-') || ':' "
                        + "|| success || ':' || checksum, ',' ORDER BY installed_rank) FROM public.flyway_schema_history")) {
                    rs.next();
                    rows.add(rs.getString(1));
                }
            }
        }
        return rows;
    }

    public static String resource(String path) throws IOException {
        try (InputStream in = DisposablePostgres.class.getClassLoader().getResourceAsStream(path)) {
            if (in == null) {
                throw new IOException("classpath resource not found: " + path);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
