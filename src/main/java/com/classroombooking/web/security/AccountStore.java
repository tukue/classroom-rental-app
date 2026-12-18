package com.classroombooking.web.security;

import java.util.Locale;
import java.util.List;
import javax.sql.DataSource;
import org.springframework.context.annotation.DependsOn;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.dao.DuplicateKeyException;

/** Login accounts are independent of customers and booking contacts. */
@Service
@DependsOn("databaseInitializer")
public class AccountStore implements UserDetailsService {
    private final JdbcTemplate jdbc;
    private final PasswordEncoder passwords;

    public AccountStore(DataSource dataSource, PasswordEncoder passwords) {
        this.jdbc = new JdbcTemplate(dataSource);
        this.passwords = passwords;
    }

    public static String normalize(String username) {
        return username == null ? "" : username.strip().toLowerCase(Locale.ROOT);
    }

    @Override
    public UserDetails loadUserByUsername(String username) {
        return jdbc.query("SELECT username, password_hash, role, enabled FROM staff_accounts WHERE username = ?",
                (rs, row) -> User.withUsername(rs.getString(1)).password(rs.getString(2))
                        .roles(rs.getString(3)).disabled(!rs.getBoolean(4)).build(), normalize(username))
                .stream().findFirst().orElseThrow(() -> new UsernameNotFoundException("Invalid credentials."));
    }

    public void create(String username, String password, String role) {
        String login = normalize(username);
        if (login.isBlank() || login.length() > 254 || !login.matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+")) {
            throw new IllegalArgumentException("A valid account email is required.");
        }
        validatePassword(password);
        if (!"STAFF".equals(role) && !"ADMIN".equals(role)) {
            throw new IllegalArgumentException("Role must be STAFF or ADMIN.");
        }
        try {
            jdbc.update("INSERT INTO staff_accounts (username, password_hash, role) VALUES (?, ?, ?)",
                    login, passwords.encode(password), role);
        } catch (DuplicateKeyException duplicate) {
            throw new AccountAlreadyExistsException();
        }
    }

    public List<StaffAccount> list() {
        return jdbc.query("SELECT username, role, enabled, created_at FROM staff_accounts ORDER BY username",
                (rs, row) -> new StaffAccount(rs.getString("username"), rs.getString("role"),
                        rs.getBoolean("enabled"), rs.getObject("created_at", java.time.OffsetDateTime.class)));
    }

    public StaffAccount get(String username) {
        return jdbc.query("SELECT username, role, enabled, created_at FROM staff_accounts WHERE username = ?",
                (rs, row) -> new StaffAccount(rs.getString("username"), rs.getString("role"),
                        rs.getBoolean("enabled"), rs.getObject("created_at", java.time.OffsetDateTime.class)),
                normalize(username)).stream().findFirst().orElseThrow(AccountNotFoundException::new);
    }

    public void resetPassword(String username, String password) {
        validatePassword(password);
        String login = normalize(username);
        boolean exists = !jdbc.query("SELECT 1 FROM staff_accounts WHERE username = ?",
                (rs, row) -> Boolean.TRUE, login).isEmpty();
        if (!exists) {
            throw new AccountNotFoundException();
        }
        jdbc.update("UPDATE staff_accounts SET password_hash = ? WHERE username = ?",
                passwords.encode(password), login);
    }

    public AccountStatus status(String username) {
        return jdbc.query("SELECT role, enabled FROM staff_accounts WHERE username = ?",
                (rs, row) -> new AccountStatus(rs.getString("role"), rs.getBoolean("enabled")), normalize(username))
                .stream().findFirst().orElseThrow(AccountNotFoundException::new);
    }

    public void setEnabled(String username, boolean enabled) {
        if (jdbc.update("UPDATE staff_accounts SET enabled = ? WHERE username = ?", enabled, normalize(username)) == 0) {
            throw new AccountNotFoundException();
        }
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
