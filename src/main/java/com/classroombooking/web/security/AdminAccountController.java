package com.classroombooking.web.security;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.security.Principal;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Admin-only staff account lifecycle API; authorization is enforced in the security filter chain. */
@RestController
@RequestMapping("/api/admin/accounts")
public class AdminAccountController {
    private final AccountManagementService management;

    public AdminAccountController(AccountManagementService management) {
        this.management = management;
    }

    @GetMapping
    public List<AccountStore.StaffAccount> list() {
        return management.list();
    }

    @PostMapping
    public ResponseEntity<AccountStore.StaffAccount> create(@Valid @RequestBody CreateAccount request) {
        AccountStore.StaffAccount account = management.create(request.username(), request.password(), request.role());
        return ResponseEntity.status(HttpStatus.CREATED).body(account);
    }

    @PutMapping("/{username}/password")
    public ResponseEntity<Void> resetPassword(@PathVariable String username,
                                              @Valid @RequestBody PasswordChange request) {
        management.resetPassword(username, request.password());
        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/{username}/enabled")
    public AccountStore.StaffAccount setEnabled(@PathVariable String username,
                                               @Valid @RequestBody EnabledChange request,
                                               Principal actor) {
        return management.setEnabled(username, request.enabled(), actor.getName());
    }

    public record CreateAccount(
            @NotBlank @Email @Size(max = 254) String username,
            // AccountStore enforces the BCrypt-compatible 72-byte UTF-8 limit.
            @NotBlank @Size(min = 15) String password,
            @NotBlank @Pattern(regexp = "STAFF|ADMIN") String role) { }

    // Keep byte-length validation in AccountStore; Bean Validation's @Size counts characters.
    public record PasswordChange(@NotBlank @Size(min = 15) String password) { }
    public record EnabledChange(Boolean enabled) {
        public EnabledChange {
            if (enabled == null) throw new IllegalArgumentException("enabled is required.");
        }
    }
}
