package com.classroombooking.web.config;

import com.classroombooking.infrastructure.database.DatabaseConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.mock.env.MockEnvironment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WebDatabaseConfigTest {
    @Test
    void applicationClockUsesStockholmWithSeasonalOffsets() {
        var zone = new WebBeans().bookingClock().getZone();
        assertEquals(java.time.ZoneId.of("Europe/Stockholm"), zone);
        assertEquals(java.time.ZoneOffset.ofHours(1), zone.getRules()
                .getOffset(java.time.Instant.parse("2026-12-01T12:00:00Z")));
        assertEquals(java.time.ZoneOffset.ofHours(2), zone.getRules()
                .getOffset(java.time.Instant.parse("2026-07-01T12:00:00Z")));
    }

    private MockEnvironment configured() {
        return new MockEnvironment()
                .withProperty("app.database.jdbc-url",
                        "jdbc:postgresql://managed.example.test/training?sslmode=require")
                .withProperty("app.database.username", "training_user")
                .withProperty("app.database.password", "test-password");
    }

    private WebDatabaseProperties properties(MockEnvironment environment) {
        return Binder.get(environment).bind("app.database", Bindable.of(WebDatabaseProperties.class))
                .orElseThrow(() -> new IllegalStateException("Database settings could not be bound."));
    }

    @Test
    void createsTheWebFactoryUsingTheExplicitManagedSettings() {
        var environment = configured();
        WebDatabaseProperties properties = properties(environment);
        assertEquals(new DatabaseConfig("jdbc:postgresql://managed.example.test/training?sslmode=require",
                "training_user", "test-password"), WebDatabaseConfig.fromProperties(
                        properties.jdbcUrl(), properties.username(), properties.password()));
        assertInstanceOf(HikariDataSource.class, new WebBeans().dataSource(properties));
    }

    @Test
    void bindsWebSettingsToTheTypedConfigurationRecord() {
        var properties = properties(configured().withProperty("app.database.seed-demo", "true"));

        assertEquals("jdbc:postgresql://managed.example.test/training?sslmode=require", properties.jdbcUrl());
        assertEquals("training_user", properties.username());
        assertEquals("test-password", properties.password());
        assertTrue(properties.seedDemo());
    }

    @ParameterizedTest
    @ValueSource(strings = {"'", "\""})
    void readsShellQuotedPrivateSettings(String quote) {
        var environment = configured()
                .withProperty("app.database.jdbc-url", quote + "jdbc:postgresql://managed.example.test/training" + quote)
                .withProperty("app.database.username", quote + "training_user" + quote)
                .withProperty("app.database.password", quote + "password with spaces" + quote);
        WebDatabaseProperties properties = properties(environment);
        assertEquals(new DatabaseConfig("jdbc:postgresql://managed.example.test/training",
                "training_user", "password with spaces"), WebDatabaseConfig.fromProperties(
                        properties.jdbcUrl(), properties.username(), properties.password()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"app.database.jdbc-url", "app.database.username", "app.database.password"})
    void missingSettingsDoNotFallBackToLocalDatabase(String key) {
        var environment = configured();
        environment.setProperty(key, " ");
        WebDatabaseProperties properties = properties(environment);
        var error = assertThrows(IllegalStateException.class,
                () -> WebDatabaseConfig.fromProperties(properties.jdbcUrl(), properties.username(),
                        properties.password()));
        String expectedSetting = switch (key) {
            case "app.database.jdbc-url" -> "JDBC_URL";
            case "app.database.username" -> "POSTGRES_USER";
            default -> "POSTGRES_PASSWORD";
        };
        assertTrue(error.getMessage().contains(expectedSetting));
    }

    @ParameterizedTest
    @ValueSource(strings = {"https://managed.example.test", "jdbc:postgresql://db.example.invalid/training"})
    void rejectsIncorrectOrPlaceholderJdbcUrls(String url) {
        var environment = configured().withProperty("app.database.jdbc-url", url);
        WebDatabaseProperties properties = properties(environment);
        assertThrows(IllegalStateException.class, () -> WebDatabaseConfig.fromProperties(
                properties.jdbcUrl(), properties.username(), properties.password()));
    }

    @Test
    void absentSettingsDoNotFallBackToLocalDatabase() {
        assertThrows(IllegalStateException.class,
                () -> WebDatabaseConfig.fromProperties("", "", ""));
    }
}
