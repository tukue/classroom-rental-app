package com.classroombooking.web.config;

import com.classroombooking.infrastructure.database.DatabaseConfig;

/** Validates the typed JDBC settings before creating the pooled datasource. */
final class WebDatabaseConfig {
    private WebDatabaseConfig() {
    }

    static DatabaseConfig fromProperties(String jdbcUrl, String username, String password) {
        String url = required(jdbcUrl, "JDBC_URL");
        if (!url.startsWith("jdbc:postgresql://") || url.contains("example.invalid")) {
            throw new IllegalStateException("Set JDBC_URL to a valid managed PostgreSQL JDBC URL.");
        }
        return new DatabaseConfig(url, required(username, "POSTGRES_USER"),
                required(password, "POSTGRES_PASSWORD"));
    }

    private static String required(String configuredValue, String name) {
        String value = configuredValue;
        if (value != null) {
            value = value.strip();
            // Shell-compatible .env values may be quoted; Java properties retain those quotes.
            if (value.length() >= 2 && ((value.startsWith("\"") && value.endsWith("\""))
                    || (value.startsWith("'") && value.endsWith("'")))) {
                value = value.substring(1, value.length() - 1);
            }
        }
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("Set " + name + " in the environment or private .env file.");
        }
        return value;
    }
}
