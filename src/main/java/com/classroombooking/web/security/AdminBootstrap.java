package com.classroombooking.web.security;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Explicit one-time bootstrap; never resets or promotes existing accounts. */
@Component
public class AdminBootstrap implements ApplicationRunner {
    private final AccountStore accounts;
    @PersistenceContext private EntityManager entityManager;
    private final String username;
    private final String password;

    public AdminBootstrap(AccountStore accounts,
                          @Value("${app.security.bootstrap-admin-email:}") String username,
                          @Value("${app.security.bootstrap-admin-password:}") String password) {
        this.accounts = accounts;
        this.username = username;
        this.password = password;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments arguments) {
        // Bootstrap is optional only when both settings are absent; partial setup is an error.
        if (username.isBlank() && password.isBlank()) return;
        if (username.isBlank() || password.isBlank()) {
            throw new IllegalArgumentException(
                    "Set both BOOTSTRAP_ADMIN_EMAIL and BOOTSTRAP_ADMIN_PASSWORD, or neither.");
        }
        entityManager.createNativeQuery("SELECT pg_advisory_xact_lock(:lockKey)")
                .setParameter("lockKey", 743219582L).getSingleResult();
        if (entityManager.createQuery("select count(a) from StaffAccountEntity a", Long.class).getSingleResult() == 0) {
            accounts.create(username, password, "ADMIN");
        }
    }
}
