package com.classroombooking.infrastructure.database;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.Objects;
import java.util.HexFormat;

/** Applies ordered JDBC schema scripts and baselines databases with the existing schema. */
public final class SchemaMigrationRunner {
    private static final long MIGRATION_LOCK_ID = 743_219_581L;
    private static final int BASELINE_VERSION = 1;
    private static final List<Migration> MIGRATIONS = List.of(
            new Migration(1, "Create classroom booking schema", "/db/migrations/V1__initial_schema.sql"),
            new Migration(2, "Assign permanent customer numbers", "/db/migrations/V2__permanent_customer_numbers.sql"),
            new Migration(3, "Add staff accounts", "/db/migrations/V3__staff_accounts.sql"),
            new Migration(4, "Attribute bookings to staff operators", "/db/migrations/V4__booking_operator.sql"),
            new Migration(5, "Add optimistic locking to mutable web records",
                    "/db/migrations/V5__optimistic_locking.sql"),
            new Migration(6, "Preserve booking cancellation and rescheduling history",
                    "/db/migrations/V6__booking_lifecycle.sql"),
            new Migration(7, "Group recurring bookings into series", "/db/migrations/V7__booking_series.sql"));

    private final ConnectionFactory connectionFactory;

    public SchemaMigrationRunner(ConnectionFactory connectionFactory) {
        this.connectionFactory = Objects.requireNonNull(connectionFactory);
    }

    /** Runs pending migrations in a transaction. */
    public void migrate() throws SQLException, IOException {
        try (Connection connection = connectionFactory.openConnection()) {
            connection.setAutoCommit(false);
            try {
                migrate(connection);
                connection.commit();
            } catch (SQLException | IOException | RuntimeException exception) {
                try {
                    connection.rollback();
                } catch (SQLException rollbackFailure) {
                    exception.addSuppressed(rollbackFailure);
                }
                throw exception;
            }
        }
    }

    /** Applies migrations inside a caller-owned transaction, allowing seed and schema setup to commit together. */
    void migrate(Connection connection) throws SQLException, IOException {
        acquireMigrationLock(connection);
        try (Statement statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS schema_migrations (
                        version INTEGER PRIMARY KEY,
                        description TEXT NOT NULL,
                        checksum CHAR(64) NOT NULL,
                        applied_at TIMESTAMPTZ NOT NULL DEFAULT now()
                    )
                    """);
        }

        int currentVersion = currentVersion(connection);
        int latestVersion = MIGRATIONS.getLast().version();
        if (currentVersion > latestVersion) {
            throw new SQLException("Database schema version " + currentVersion
                    + " is newer than this application supports (" + latestVersion + ").");
        }
        validateAppliedChecksums(connection, currentVersion);

        if (currentVersion == 0) {
            SchemaState state = inspectSchema(connection);
            if (state.hasAnyTables()) {
                if (!state.isComplete()) {
                    throw new SQLException("Existing database has an incomplete classroom booking schema; "
                            + "refusing to baseline or overwrite it.");
                }
                recordMigration(connection, MIGRATIONS.getFirst(),
                        "Baseline existing classroom booking schema");
                currentVersion = BASELINE_VERSION;
            }
        }

        for (Migration migration : MIGRATIONS) {
            if (migration.version() > currentVersion) {
                executeScript(connection, migration.resourcePath());
                recordMigration(connection, migration, migration.description());
            }
        }
    }

    private void acquireMigrationLock(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute("SELECT pg_advisory_xact_lock(" + MIGRATION_LOCK_ID + ")");
        }
    }

    private int currentVersion(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery("SELECT COALESCE(MAX(version), 0) FROM schema_migrations")) {
            result.next();
            return result.getInt(1);
        }
    }

    private SchemaState inspectSchema(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery("""
                     SELECT to_regclass('customers') IS NOT NULL,
                            to_regclass('booking_users') IS NOT NULL,
                            to_regclass('classrooms') IS NOT NULL,
                            to_regclass('equipment') IS NOT NULL,
                            to_regclass('classroom_equipment') IS NOT NULL,
                            to_regclass('bookings') IS NOT NULL,
                            to_regclass('applied_database_seeds') IS NOT NULL
                     """)) {
            result.next();
            boolean[] tables = new boolean[7];
            for (int index = 0; index < tables.length; index++) {
                tables[index] = result.getBoolean(index + 1);
            }
            return new SchemaState(tables);
        }
    }

    private void validateAppliedChecksums(Connection connection, int currentVersion) throws SQLException, IOException {
        for (Migration migration : MIGRATIONS) {
            if (migration.version() <= currentVersion) {
                try (var statement = connection.prepareStatement(
                        "SELECT checksum FROM schema_migrations WHERE version = ?")) {
                    statement.setInt(1, migration.version());
                    try (ResultSet result = statement.executeQuery()) {
                        if (!result.next()) {
                            throw new SQLException("Migration history is missing version " + migration.version() + ".");
                        }
                        String appliedChecksum = result.getString(1).strip();
                        if (!checksum(migration.resourcePath()).equals(appliedChecksum)) {
                            throw new SQLException("Applied migration V" + migration.version()
                                    + " has changed; add a new migration instead of editing it.");
                        }
                    }
                }
            }
        }
    }

    private void recordMigration(Connection connection, Migration migration, String description)
            throws SQLException, IOException {
        try (var statement = connection.prepareStatement(
                "INSERT INTO schema_migrations (version, description, checksum) VALUES (?, ?, ?)")) {
            statement.setInt(1, migration.version());
            statement.setString(2, description);
            statement.setString(3, checksum(migration.resourcePath()));
            statement.executeUpdate();
        }
    }

    private String checksum(String resourcePath) throws IOException {
        try (InputStream input = SchemaMigrationRunner.class.getResourceAsStream(resourcePath)) {
            if (input == null) {
                throw new IOException("Database migration not found: " + resourcePath);
            }
            try {
                return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(input.readAllBytes()));
            } catch (NoSuchAlgorithmException exception) {
                throw new IllegalStateException("SHA-256 is unavailable.", exception);
            }
        }
    }

    private void executeScript(Connection connection, String resourcePath) throws SQLException, IOException {
        String script;
        try (InputStream input = SchemaMigrationRunner.class.getResourceAsStream(resourcePath)) {
            if (input == null) {
                throw new IOException("Database migration not found: " + resourcePath);
            }
            script = new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
        try (Statement statement = connection.createStatement()) {
            for (String sql : SqlScriptParser.splitStatements(script)) {
                statement.execute(sql);
            }
        }
    }

    private record Migration(int version, String description, String resourcePath) { }

    private record SchemaState(boolean[] tables) {
        boolean hasAnyTables() {
            for (boolean table : tables) {
                if (table) {
                    return true;
                }
            }
            return false;
        }

        boolean isComplete() {
            for (boolean table : tables) {
                if (!table) {
                    return false;
                }
            }
            return true;
        }
    }
}
