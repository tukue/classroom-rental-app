package com.classroombooking.infrastructure.database;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Objects;
import java.util.stream.Collectors;

/** Applies versioned schema migrations and optional demonstration data at application startup. */
public final class DatabaseInitializer {
    private final ConnectionFactory connectionFactory;

    public DatabaseInitializer(ConnectionFactory connectionFactory) {
        this.connectionFactory = Objects.requireNonNull(connectionFactory);
    }

    /** Applies schema migrations and the demonstration seed in one transaction. */
    public void initialize() throws SQLException, IOException {
        initialize(true);
    }

    /** Applies schema migrations and optionally installs the one-time demonstration inventory. */
    public void initialize(boolean includeDemonstrationSeed) throws SQLException, IOException {
        try (Connection connection = connectionFactory.openConnection()) {
            connection.setAutoCommit(false);
            try {
                new SchemaMigrationRunner(connectionFactory).migrate(connection);
                if (includeDemonstrationSeed) {
                    applyDemonstrationSeed(connection);
                }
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

    private void applyDemonstrationSeed(Connection connection) throws SQLException, IOException {
        try (Statement statement = connection.createStatement()) {
            // The marker and seed commit together, including on concurrent startup.
            int inserted = statement.executeUpdate("""
                    INSERT INTO applied_database_seeds (name) VALUES ('demonstration-inventory')
                    ON CONFLICT DO NOTHING
                    """);
            if (inserted == 1) {
                executeScript(connection, "/db/seed.sql");
            }
        }
    }

    private void executeScript(Connection connection, String resourcePath)
            throws IOException, SQLException {
        String script = readResource(resourcePath);
        try (Statement statement = connection.createStatement()) {
            for (String sql : SqlScriptParser.splitStatements(script)) {
                statement.execute(sql);
            }
        }
    }

    private String readResource(String resourcePath) throws IOException {
        InputStream inputStream = DatabaseInitializer.class.getResourceAsStream(resourcePath);
        if (inputStream == null) {
            throw new IOException("Database script not found: " + resourcePath);
        }
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(inputStream, StandardCharsets.UTF_8))) {
            return reader.lines()
                    .collect(Collectors.joining("\n"));
        }
    }
}
