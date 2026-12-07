package com.classroombooking.web.config;

import com.classroombooking.infrastructure.database.DatabaseConfig;
import com.classroombooking.infrastructure.database.DatabaseManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.env.MockEnvironment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WebDatabaseConfigTest {
    private MockEnvironment configured() {
        return new MockEnvironment()
                .withProperty("JDBC_URL", "jdbc:postgresql://managed.example.test/training?sslmode=require")
                .withProperty("POSTGRES_USER", "training_user")
                .withProperty("POSTGRES_PASSWORD", "test-password");
    }

    @Test
    void createsTheWebFactoryUsingTheExplicitManagedSettings() {
        var environment = configured();
        assertEquals(new DatabaseConfig("jdbc:postgresql://managed.example.test/training?sslmode=require",
                "training_user", "test-password"), WebDatabaseConfig.fromEnvironment(environment));
        assertInstanceOf(DatabaseManager.class, new WebBeans().connectionFactory(environment));
    }

    @ParameterizedTest
    @ValueSource(strings = {"'", "\""})
    void readsShellQuotedPrivateSettings(String quote) {
        var environment = configured()
                .withProperty("JDBC_URL", quote + "jdbc:postgresql://managed.example.test/training" + quote)
                .withProperty("POSTGRES_USER", quote + "training_user" + quote)
                .withProperty("POSTGRES_PASSWORD", quote + "password with spaces" + quote);
        assertEquals(new DatabaseConfig("jdbc:postgresql://managed.example.test/training",
                "training_user", "password with spaces"), WebDatabaseConfig.fromEnvironment(environment));
    }

    @ParameterizedTest
    @ValueSource(strings = {"JDBC_URL", "POSTGRES_USER", "POSTGRES_PASSWORD"})
    void missingSettingsDoNotFallBackToLocalDatabase(String key) {
        var environment = configured();
        environment.setProperty(key, " ");
        var error = assertThrows(IllegalStateException.class,
                () -> WebDatabaseConfig.fromEnvironment(environment));
        assertTrue(error.getMessage().contains(key));
    }

    @ParameterizedTest
    @ValueSource(strings = {"https://managed.example.test", "jdbc:postgresql://db.example.invalid/training"})
    void rejectsIncorrectOrPlaceholderJdbcUrls(String url) {
        var environment = configured().withProperty("JDBC_URL", url);
        assertThrows(IllegalStateException.class, () -> WebDatabaseConfig.fromEnvironment(environment));
    }

    @Test
    void absentSettingsDoNotFallBackToLocalDatabase() {
        assertThrows(IllegalStateException.class, () -> WebDatabaseConfig.fromEnvironment(new MockEnvironment()));
    }
}
