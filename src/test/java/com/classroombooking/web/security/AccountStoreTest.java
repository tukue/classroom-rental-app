package com.classroombooking.web.security;

import com.classroombooking.infrastructure.persistence.jpa.StaffAccountEntity;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import org.springframework.test.util.ReflectionTestUtils;

class AccountStoreTest {
    private final EntityManager entityManager = mock(EntityManager.class);
    private final PasswordEncoder passwords = PasswordEncoderFactories.createDelegatingPasswordEncoder();
    private final AccountStore accounts = new AccountStore(passwords);

    AccountStoreTest() {
        ReflectionTestUtils.setField(accounts, "entityManager", entityManager);
    }

    @Test
    void storesNormalizedEmailAndEncodedPassword() {
        accounts.create(" Alice@Example.test ", "a sufficiently long password", "STAFF");
        var saved = org.mockito.ArgumentCaptor.forClass(StaffAccountEntity.class);
        verify(entityManager).persist(saved.capture());
        assertEquals("alice@example.test", saved.getValue().username());
        assertEquals("STAFF", saved.getValue().role());
        assertTrue(saved.getValue().enabled());
        assertTrue(saved.getValue().userDetails().getPassword().startsWith("{bcrypt}"));
        assertTrue(passwords.matches("a sufficiently long password", saved.getValue().userDetails().getPassword()));
        verify(entityManager).flush();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"short", "😀😀😀😀😀😀😀😀", "密密密密密密密密密密密密密密密密密密密密密密密密密"})
    void rejectsUnsafePasswordBeforeDatabaseAccess(String password) {
        assertThrows(IllegalArgumentException.class,
                () -> accounts.create("alice@example.test", password, "STAFF"));
        verifyNoInteractions(entityManager);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"no-email", "a b@example.test"})
    void rejectsInvalidEmailBeforeDatabaseAccess(String email) {
        assertThrows(IllegalArgumentException.class,
                () -> accounts.create(email, "a sufficiently long password", "ADMIN"));
        verifyNoInteractions(entityManager);
    }

    @Test
    void rejectsUnknownRole() {
        assertThrows(IllegalArgumentException.class,
                () -> accounts.create("alice@example.test", "a sufficiently long password", "OWNER"));
        verifyNoInteractions(entityManager);
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource(value = {
            "admin@example.test|''",
            "admin@example.test|'   '",
            "''|a sufficiently long password",
            "'   '|a sufficiently long password"
    }, delimiter = '|')
    void bootstrapRejectsIncompleteSettingsBeforeDatabaseAccess(String email, String password) {
        var error = assertThrows(IllegalArgumentException.class,
                () -> new AdminBootstrap(accounts, email, password).run(null));
        assertEquals("Set both BOOTSTRAP_ADMIN_EMAIL and BOOTSTRAP_ADMIN_PASSWORD, or neither.",
                error.getMessage());
        verifyNoInteractions(entityManager);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   "})
    void bootstrapDoesNothingWithoutExplicitCredentials(String email) {
        assertDoesNotThrow(() -> new AdminBootstrap(accounts, email, "   ").run(null));
        verifyNoInteractions(entityManager);
    }
}
