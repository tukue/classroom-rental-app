package com.classroombooking.infrastructure.persistence.jpa;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.OffsetDateTime;

@Entity
@Table(name = "staff_accounts")
public class StaffAccountEntity {
    @Id
    @Column(name = "username", length = 254, nullable = false)
    private String username;

    @Column(name = "password_hash", length = 255, nullable = false)
    private String passwordHash;

    @Column(name = "role", length = 10, nullable = false)
    private String role;

    @Column(name = "enabled", nullable = false)
    private boolean enabled;

    @Column(name = "created_at", nullable = false, insertable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Version
    @Column(nullable = false)
    private long version;

    public StaffAccountEntity(String username, String passwordHash, String role, boolean enabled) {
        this.username = username;
        this.passwordHash = passwordHash;
        this.role = role;
        this.enabled = enabled;
    }

    protected StaffAccountEntity() { }

    public String username() { return username; }
    public String role() { return role; }
    public boolean enabled() { return enabled; }
    public OffsetDateTime createdAt() { return createdAt; }

    public org.springframework.security.core.userdetails.UserDetails userDetails() {
        return org.springframework.security.core.userdetails.User.withUsername(username).password(passwordHash)
                .roles(role).disabled(!enabled).build();
    }

    public void replacePasswordHash(String passwordHash) {
        this.passwordHash = passwordHash;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }
}
