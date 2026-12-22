package com.classroombooking.infrastructure.database;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Custom JDBC migration integration tests; run against isolated PostgreSQL only. */
@EnabledIfSystemProperty(named = "db.integration", matches = "true")
class SchemaMigrationRunnerIntegrationTest {
    private final ConnectionFactory database = DatabaseManager.getInstance();

    @Test
    void migratesAnEmptySchemaAndRecordsVersionOnce() throws Exception {
        String schema = createSchema();
        try {
            SchemaMigrationRunner runner = new SchemaMigrationRunner(schemaConnections(schema));

            runner.migrate();
            runner.migrate();

            try (Connection connection = schemaConnections(schema).openConnection();
                 var statement = connection.createStatement();
                 var result = statement.executeQuery("""
                         SELECT count(*) FROM schema_migrations WHERE version = 1
                         """)) {
                assertTrue(result.next());
                assertEquals(1, result.getInt(1));
            }
            assertEquals(1, tableCount(schema, "bookings"));
            assertEquals(1, tableCount(schema, "staff_accounts"));
            try (Connection connection = schemaConnections(schema).openConnection();
                 var statement = connection.createStatement();
                 var result = statement.executeQuery("SELECT count(*) FROM schema_migrations WHERE version = 3")) {
                assertTrue(result.next());
                assertEquals(1, result.getInt(1));
            }
        } finally {
            dropSchema(schema);
        }
    }

    @Test
    void baselinesTheLegacySchemaAndPreservesExistingRows() throws Exception {
        String schema = createSchema();
        UUID customerId = UUID.randomUUID();
        String email = "baseline-" + UUID.randomUUID() + "@example.test";
        try {
            try (Connection connection = schemaConnections(schema).openConnection()) {
                connection.setAutoCommit(false);
                executeLegacySchema(connection);
                try (var insert = connection.prepareStatement("""
                        INSERT INTO customers (customer_id, customer_type, display_name, email)
                        VALUES (?, 'INDIVIDUAL', 'Baseline Customer', ?)
                        """)) {
                    insert.setObject(1, customerId);
                    insert.setString(2, email);
                    insert.executeUpdate();
                }
                connection.commit();
            }

            new SchemaMigrationRunner(schemaConnections(schema)).migrate();

            try (Connection connection = schemaConnections(schema).openConnection();
                 var statement = connection.prepareStatement("""
                         SELECT description FROM schema_migrations WHERE version = 1
                         """)) {
                try (var result = statement.executeQuery()) {
                    assertTrue(result.next());
                    assertEquals("Baseline existing classroom booking schema", result.getString(1));
                }
            }
            try (Connection connection = schemaConnections(schema).openConnection();
                 var statement = connection.prepareStatement(
                         "SELECT customer_id, customer_number FROM customers WHERE email = ?")) {
                statement.setString(1, email);
                try (var result = statement.executeQuery()) {
                    assertTrue(result.next());
                    assertEquals(customerId, result.getObject(1, UUID.class));
                    assertEquals(1L, result.getLong("customer_number"));
                }
            }
        } finally {
            dropSchema(schema);
        }
    }

    @Test
    void refusesToBaselineAnIncompleteExistingSchema() throws Exception {
        String schema = createSchema();
        try {
            try (Connection connection = schemaConnections(schema).openConnection();
                 Statement statement = connection.createStatement()) {
                statement.execute("CREATE TABLE customers (customer_id UUID PRIMARY KEY)");
            }

            SQLException error = assertThrows(SQLException.class,
                    () -> new SchemaMigrationRunner(schemaConnections(schema)).migrate());

            assertTrue(error.getMessage().contains("incomplete classroom booking schema"));
            // The runner rolls back the transaction that created the history table.
            assertEquals(0, tableCount(schema, "schema_migrations"));
        } finally {
            dropSchema(schema);
        }
    }

    @Test
    void refusesToStartWhenTheDatabaseVersionIsNewerThanTheApplication() throws Exception {
        String schema = createSchema();
        try {
            try (Connection connection = schemaConnections(schema).openConnection();
                Statement statement = connection.createStatement()) {
                statement.execute("CREATE TABLE schema_migrations (version INTEGER PRIMARY KEY, "
                        + "description TEXT NOT NULL, checksum CHAR(64) NOT NULL, "
                        + "applied_at TIMESTAMPTZ NOT NULL DEFAULT now())");
                statement.execute("INSERT INTO schema_migrations (version, description, checksum) "
                        + "VALUES (99, 'future', repeat('0', 64))");
            }

            SQLException error = assertThrows(SQLException.class,
                    () -> new SchemaMigrationRunner(schemaConnections(schema)).migrate());

            assertTrue(error.getMessage().contains("newer than this application supports"));
        } finally {
            dropSchema(schema);
        }
    }

    @Test
    void refusesToStartWhenAnAppliedMigrationChecksumChanges() throws Exception {
        String schema = createSchema();
        try {
            SchemaMigrationRunner runner = new SchemaMigrationRunner(schemaConnections(schema));
            runner.migrate();
            try (Connection connection = schemaConnections(schema).openConnection();
                 Statement statement = connection.createStatement()) {
                statement.execute("UPDATE schema_migrations SET checksum = repeat('0', 64) WHERE version = 1");
            }

            SQLException error = assertThrows(SQLException.class, runner::migrate);

            assertTrue(error.getMessage().contains("has changed"));
        } finally {
            dropSchema(schema);
        }
    }

    @Test
    void provisionsFirstAdminOnceAndLoadsStaffAccounts() throws Exception {
        String schema = createSchema();
        try {
            new SchemaMigrationRunner(schemaConnections(schema)).migrate();
            javax.sql.DataSource source = org.mockito.Mockito.mock(javax.sql.DataSource.class);
            org.mockito.Mockito.when(source.getConnection())
                    .thenAnswer(invocation -> schemaConnections(schema).openConnection());
            var encoder = org.springframework.security.crypto.factory.PasswordEncoderFactories
                    .createDelegatingPasswordEncoder();
            var accounts = new com.classroombooking.web.security.AccountStore(source, encoder);
            var bootstrap = new com.classroombooking.web.security.AdminBootstrap(accounts, source,
                    " Admin@Example.test ", "original administrator password");
            bootstrap.run(null);
            new com.classroombooking.web.security.AdminBootstrap(accounts, source,
                    "admin@example.test", "replacement administrator password").run(null);
            var admin = accounts.loadUserByUsername("ADMIN@example.test");
            assertTrue(admin.isEnabled());
            assertTrue(encoder.matches("original administrator password", admin.getPassword()));
            assertTrue(admin.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN")));
            accounts.create("staff@example.test", "a separate staff password", "STAFF");
            assertTrue(accounts.loadUserByUsername("staff@example.test").getAuthorities().stream()
                    .anyMatch(a -> a.getAuthority().equals("ROLE_STAFF")));
            assertThrows(com.classroombooking.web.security.AccountAlreadyExistsException.class,
                    () -> accounts.create("STAFF@example.test", "another staff password", "ADMIN"));
            assertThrows(org.springframework.security.core.userdetails.UsernameNotFoundException.class,
                    () -> accounts.loadUserByUsername("unknown@example.test"));
        } finally {
            dropSchema(schema);
        }
    }

    @Test
    void upgradesCustomerNumberSchemaWithoutChangingCustomerNumbers() throws Exception {
        String schema = createSchema();
        UUID customerId = UUID.randomUUID();
        try {
            var runner = new SchemaMigrationRunner(schemaConnections(schema));
            runner.migrate();
            // Recreate the deployed V2 state: customer numbers exist; accounts do not yet exist.
            try (Connection connection = schemaConnections(schema).openConnection();
                 Statement statement = connection.createStatement()) {
                statement.execute("ALTER TABLE bookings DROP COLUMN created_by_username");
                statement.execute("DELETE FROM schema_migrations WHERE version = 4");
                statement.execute("DROP TABLE staff_accounts");
                statement.execute("DELETE FROM schema_migrations WHERE version = 3");
            }
            try (Connection connection = schemaConnections(schema).openConnection();
                 var statement = connection.prepareStatement(
                         "INSERT INTO customers (customer_id, customer_type, display_name, email, customer_number) "
                                 + "VALUES (?, 'INDIVIDUAL', 'Upgrade Customer', 'upgrade@example.test', 42)")) {
                statement.setObject(1, customerId);
                statement.executeUpdate();
            }
            runner.migrate();
            runner.migrate();
            assertEquals(1, tableCount(schema, "staff_accounts"));
            try (Connection connection = schemaConnections(schema).openConnection();
                 var statement = connection.prepareStatement(
                         "SELECT customer_number FROM customers WHERE customer_id = ?")) {
                statement.setObject(1, customerId);
                try (var result = statement.executeQuery()) {
                    assertTrue(result.next());
                    assertEquals(42, result.getLong(1));
                }
            }
        } finally {
            dropSchema(schema);
        }
    }

    private String createSchema() throws SQLException {
        String name = "test_migration_" + UUID.randomUUID().toString().replace("-", "");
        try (Connection connection = database.openConnection(); Statement statement = connection.createStatement()) {
            statement.execute("CREATE SCHEMA " + name);
        }
        return name;
    }

    private ConnectionFactory schemaConnections(String schema) {
        return () -> {
            Connection connection = database.openConnection();
            connection.setSchema(schema);
            return connection;
        };
    }

    private int tableCount(String schema, String table) throws SQLException {
        try (Connection connection = schemaConnections(schema).openConnection();
             var statement = connection.prepareStatement("""
                     SELECT count(*) FROM information_schema.tables
                     WHERE table_schema = ? AND table_name = ?
                     """)) {
            statement.setString(1, schema);
            statement.setString(2, table);
            try (var result = statement.executeQuery()) {
                result.next();
                return result.getInt(1);
            }
        }
    }

    private void executeLegacySchema(Connection connection) throws IOException, SQLException {
        String script;
        try (InputStream input = DatabaseInitializer.class.getResourceAsStream("/db/schema.sql")) {
            if (input == null) {
                throw new IOException("Legacy schema not found.");
            }
            script = new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
        try (Statement statement = connection.createStatement()) {
            for (String sql : SqlScriptParser.splitStatements(script)) {
                statement.execute(sql);
            }
        }
    }

    private void dropSchema(String schema) throws SQLException {
        try (Connection connection = database.openConnection(); Statement statement = connection.createStatement()) {
            statement.execute("DROP SCHEMA " + schema + " CASCADE");
        }
    }
}
