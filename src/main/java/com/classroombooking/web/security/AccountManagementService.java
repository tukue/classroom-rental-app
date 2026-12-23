package com.classroombooking.web.security;

import com.classroombooking.application.persistence.ConcurrentUpdateException;
import java.util.Objects;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.session.SessionInformation;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Account lifecycle operations, including invalidating sessions after credential changes. */
@Service
public class AccountManagementService {
    private static final long ACCOUNT_ADMIN_LOCK = 743219583L;

    private final AccountStore accounts;
    private final SessionRegistry sessions;
    @PersistenceContext private EntityManager entityManager;

    public AccountManagementService(AccountStore accounts, SessionRegistry sessions) {
        this.accounts = accounts;
        this.sessions = sessions;
    }

    public java.util.List<AccountStore.StaffAccount> list() {
        return accounts.list();
    }

    public AccountStore.StaffAccount create(String username, String password, String role) {
        accounts.create(username, password, role);
        return accounts.get(username);
    }

    @Transactional
    public void resetPassword(String username, String password) {
        String normalized = AccountStore.normalize(username);
        accounts.resetPassword(normalized, password);
        flushAccountChanges();
        revokeSessions(normalized);
    }

    @Transactional
    public AccountStore.StaffAccount setEnabled(String username, boolean enabled, String actor) {
        String normalized = AccountStore.normalize(username);
        if (!enabled && Objects.equals(normalized, AccountStore.normalize(actor))) {
            throw new IllegalArgumentException("You cannot disable your own account.");
        }
        entityManager.createNativeQuery("SELECT pg_advisory_xact_lock(:lockKey)")
                .setParameter("lockKey", ACCOUNT_ADMIN_LOCK).getSingleResult();
        AccountStore.AccountStatus current = accounts.status(normalized);
        if (!enabled && "ADMIN".equals(current.role()) && current.enabled()) {
            Long enabledAdmins = entityManager.createQuery(
                            "select count(a) from StaffAccountEntity a where a.role = 'ADMIN' and a.enabled = true", Long.class)
                    .getSingleResult();
            if (enabledAdmins <= 1) {
                throw new IllegalArgumentException("The last enabled administrator cannot be disabled.");
            }
        }
        accounts.setEnabled(normalized, enabled);
        flushAccountChanges();
        if (!enabled) revokeSessions(normalized);
        return accounts.get(normalized);
    }

    private void revokeSessions(String username) {
        for (Object principal : sessions.getAllPrincipals()) {
            String principalName = principal instanceof UserDetails details ? details.getUsername()
                    : principal instanceof String value ? value : null;
            if (username.equals(AccountStore.normalize(principalName))) {
                for (SessionInformation session : sessions.getAllSessions(principal, false)) session.expireNow();
            }
        }
    }

    private void flushAccountChanges() {
        try {
            entityManager.flush();
        } catch (RuntimeException exception) {
            for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
                if (cause instanceof jakarta.persistence.OptimisticLockException
                        || cause instanceof org.springframework.dao.OptimisticLockingFailureException) {
                    throw new ConcurrentUpdateException(exception);
                }
            }
            throw exception;
        }
    }
}
