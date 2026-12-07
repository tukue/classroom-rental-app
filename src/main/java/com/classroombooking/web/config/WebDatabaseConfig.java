package com.classroombooking.web.config;

import com.classroombooking.infrastructure.database.DatabaseConfig;
import org.springframework.core.env.Environment;

/** Reads managed JDBC settings from Spring's environment and imported private .env. */
final class WebDatabaseConfig {
    private WebDatabaseConfig() {
    }

    static DatabaseConfig fromEnvironment(Environment environment) {
        String url = required(environment, "JDBC_URL");
        if (!url.startsWith("jdbc:postgresql://") || url.contains("example.invalid")) {
            throw new IllegalStateException("Set JDBC_URL to a valid managed PostgreSQL JDBC URL.");
        }
        return new DatabaseConfig(url, required(environment, "POSTGRES_USER"),
                required(environment, "POSTGRES_PASSWORD"));
    }

    private static String required(Environment environment, String name) {
        String value = environment.getProperty(name);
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
