package com.classroombooking.web.security;

import java.util.Locale;
import java.util.List;
import com.classroombooking.infrastructure.persistence.jpa.StaffAccountEntity;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.context.annotation.DependsOn;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

/** Login accounts are independent of customers and booking contacts. */
@Service
@DependsOn("databaseInitializer")
public class AccountStore implements UserDetailsService {
    @PersistenceContext private EntityManager entityManager;
    private final PasswordEncoder passwords;

    public AccountStore(PasswordEncoder passwords) {
        this.passwords = passwords;
    }

    public static String normalize(String username) {
        return username == null ? "" : username.strip().toLowerCase(Locale.ROOT);
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public UserDetails loadUserByUsername(String username) {
        StaffAccountEntity account = entityManager.find(StaffAccountEntity.class, normalize(username));
        if (account == null) throw new UsernameNotFoundException("Invalid credentials.");
        return User.withUsername(account.username).password(account.passwordHash)
                .roles(account.role).disabled(!account.enabled).build();
    }

    @org.springframework.transaction.annotation.Transactional
    public void create(String username, String password, String role) {
        String login = normalize(username);
        if (login.isBlank() || login.length() > 254 || !login.matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+")) {
            throw new IllegalArgumentException("A valid account email is required.");
        }
        validatePassword(password);
        if (!"STAFF".equals(role) && !"ADMIN".equals(role)) {
            throw new IllegalArgumentException("Role must be STAFF or ADMIN.");
        }
        StaffAccountEntity account = new StaffAccountEntity(login, passwords.encode(password), role, true);
        try {
            entityManager.persist(account);
            entityManager.flush();
        } catch (RuntimeException exception) {
            if (isUniqueViolation(exception)) throw new AccountAlreadyExistsException();
            throw exception;
        }
    }

    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public List<StaffAccount> list() {
        return entityManager.createQuery("select a from StaffAccountEntity a order by a.username", StaffAccountEntity.class)
                .getResultList().stream().map(AccountStore::staffAccount).toList();
    }

    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public StaffAccount get(String username) {
        StaffAccountEntity account = entityManager.find(StaffAccountEntity.class, normalize(username));
        if (account == null) throw new AccountNotFoundException();
        return staffAccount(account);
    }

    @org.springframework.transaction.annotation.Transactional
    public void resetPassword(String username, String password) {
        validatePassword(password);
        StaffAccountEntity account = requireAccount(username);
        account.passwordHash = passwords.encode(password);
    }

    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public AccountStatus status(String username) {
        StaffAccountEntity account = requireAccount(username);
        return new AccountStatus(account.role, account.enabled);
    }

    @org.springframework.transaction.annotation.Transactional
    public void setEnabled(String username, boolean enabled) {
        requireAccount(username).enabled = enabled;
    }

    private StaffAccountEntity requireAccount(String username) {
        StaffAccountEntity account = entityManager.find(StaffAccountEntity.class, normalize(username));
        if (account == null) throw new AccountNotFoundException();
        return account;
    }

    private static StaffAccount staffAccount(StaffAccountEntity account) {
        return new StaffAccount(account.username, account.role, account.enabled, account.createdAt);
    }

    private static boolean isUniqueViolation(Throwable exception) {
        for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
            if (cause instanceof ConstraintViolationException violation && violation.getSQLException() != null
                    && "23505".equals(violation.getSQLException().getSQLState())) return true;
        }
        return false;
    }

    private static void validatePassword(String password) {
        if (password == null || password.codePointCount(0, password.length()) < 15
                || password.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 72) {
            throw new IllegalArgumentException("Password must contain at least 15 characters and at most 72 UTF-8 bytes.");
        }
    }

    public record StaffAccount(String username, String role, boolean enabled, java.time.OffsetDateTime createdAt) { }
    public record AccountStatus(String role, boolean enabled) { }
}
