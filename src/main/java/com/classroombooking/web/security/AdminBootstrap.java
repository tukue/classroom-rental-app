package com.classroombooking.web.security;

import javax.sql.DataSource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/** Explicit one-time bootstrap; never resets or promotes existing accounts. */
@Component
public class AdminBootstrap implements ApplicationRunner {
    private final AccountStore accounts;
    private final DataSource dataSource;
    private final String username;
    private final String password;

    public AdminBootstrap(AccountStore accounts, DataSource dataSource,
                          @Value("${app.security.bootstrap-admin-email:}") String username,
                          @Value("${app.security.bootstrap-admin-password:}") String password) {
        this.accounts = accounts;
        this.dataSource = dataSource;
        this.username = username;
        this.password = password;
    }

    @Override
    public void run(ApplicationArguments arguments) {
        // Bootstrap is optional only when both settings are absent; partial setup is an error.
        if (username.isBlank() && password.isEmpty()) return;
        if (username.isBlank() || password.isEmpty()) {
            throw new IllegalArgumentException(
                    "Set both BOOTSTRAP_ADMIN_EMAIL and BOOTSTRAP_ADMIN_PASSWORD, or neither.");
        }
        new TransactionTemplate(new DataSourceTransactionManager(dataSource)).executeWithoutResult(status -> {
            JdbcTemplate jdbc = new JdbcTemplate(dataSource);
            jdbc.execute("SELECT pg_advisory_xact_lock(743219582)");
            if (jdbc.queryForObject("SELECT count(*) FROM staff_accounts", Long.class) == 0) {
                accounts.create(username, password, "ADMIN");
            }
        });
    }
}
