package com.classroombooking.web.security;

import java.util.Objects;
import javax.sql.DataSource;
import org.springframework.jdbc.core.JdbcTemplate;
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
    private final JdbcTemplate jdbc;

    public AccountManagementService(AccountStore accounts, SessionRegistry sessions, DataSource dataSource) {
        this.accounts = accounts;
        this.sessions = sessions;
        this.jdbc = new JdbcTemplate(dataSource);
    }

    public java.util.List<AccountStore.StaffAccount> list() {
        return accounts.list();
    }

    public AccountStore.StaffAccount create(String username, String password, String role) {
        accounts.create(username, password, role);
        return accounts.get(username);
    }

    public void resetPassword(String username, String password) {
        String normalized = AccountStore.normalize(username);
        accounts.resetPassword(normalized, password);
        revokeSessions(normalized);
    }

    @Transactional
    public AccountStore.StaffAccount setEnabled(String username, boolean enabled, String actor) {
        String normalized = AccountStore.normalize(username);
        if (!enabled && Objects.equals(normalized, AccountStore.normalize(actor))) {
            throw new IllegalArgumentException("You cannot disable your own account.");
        }
        jdbc.execute("SELECT pg_advisory_xact_lock(" + ACCOUNT_ADMIN_LOCK + ")");
        AccountStore.AccountStatus current = accounts.status(normalized);
        if (!enabled && "ADMIN".equals(current.role()) && current.enabled()) {
            Integer enabledAdmins = jdbc.queryForObject(
                    "SELECT count(*) FROM staff_accounts WHERE role = 'ADMIN' AND enabled = TRUE", Integer.class);
            if (enabledAdmins != null && enabledAdmins <= 1) {
                throw new IllegalArgumentException("The last enabled administrator cannot be disabled.");
            }
        }
        accounts.setEnabled(normalized, enabled);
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
}
