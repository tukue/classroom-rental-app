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

/** Creates the relational schema and applies idempotent starter data at application startup. */
public final class DatabaseInitializer {
    private final ConnectionFactory connectionFactory;

    public DatabaseInitializer(ConnectionFactory connectionFactory) {
        this.connectionFactory = Objects.requireNonNull(connectionFactory);
    }

    /** Applies schema and seed scripts as one transaction. */
    public void initialize() throws SQLException, IOException {
        try (Connection connection = connectionFactory.openConnection()) {
            connection.setAutoCommit(false);
            try {
                executeScript(connection, "/db/schema.sql");
                applySeed(connection, "demonstration-inventory", "/db/seed.sql");
                // A separate marker also upgrades databases whose demonstration seed already ran.
                applySeed(connection, "blackboard-equipment", "/db/blackboard-equipment.sql");
                connection.commit();
            } catch (SQLException | IOException exception) {
                connection.rollback();
                throw exception;
            }
        }
    }

    private void applySeed(Connection connection, String name, String resourcePath)
            throws SQLException, IOException {
        try (var marker = connection.prepareStatement(
                "INSERT INTO applied_database_seeds (name) VALUES (?) ON CONFLICT DO NOTHING")) {
            marker.setString(1, name);
            if (marker.executeUpdate() == 1) {
                executeScript(connection, resourcePath);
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
