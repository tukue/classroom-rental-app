package com.classroombooking.web.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Web database behavior settings; demonstration inventory is disabled unless explicitly enabled. */
@ConfigurationProperties(prefix = "app.database")
public record WebDatabaseProperties(boolean seedDemo) {
}
