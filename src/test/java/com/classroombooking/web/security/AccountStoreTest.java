package com.classroombooking.web.security;

import java.sql.Connection;
import java.sql.PreparedStatement;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AccountStoreTest {
    private final DataSource dataSource = mock(DataSource.class);
    private final PasswordEncoder passwords = PasswordEncoderFactories.createDelegatingPasswordEncoder();
    private final AccountStore accounts = new AccountStore(dataSource, passwords);

    @Test
    void storesNormalizedEmailAndEncodedPassword() throws Exception {
        Connection connection = mock(Connection.class);
        PreparedStatement statement = mock(PreparedStatement.class);
        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.prepareStatement(anyString())).thenReturn(statement);
        accounts.create(" Alice@Example.test ", "a sufficiently long password", "STAFF");
        verify(statement).setString(1, "alice@example.test");
        var hash = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(statement).setString(eq(2), hash.capture());
        assertNotEquals("a sufficiently long password", hash.getValue());
        assertTrue(passwords.matches("a sufficiently long password", hash.getValue()));
        verify(statement).setString(3, "STAFF");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"short", "😀😀😀😀😀😀😀😀", "密密密密密密密密密密密密密密密密密密密密密密密密密"})
    void rejectsUnsafePasswordBeforeDatabaseAccess(String password) {
        assertThrows(IllegalArgumentException.class,
                () -> accounts.create("alice@example.test", password, "STAFF"));
        verifyNoInteractions(dataSource);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"no-email", "a b@example.test"})
    void rejectsInvalidEmailBeforeDatabaseAccess(String email) {
        assertThrows(IllegalArgumentException.class,
                () -> accounts.create(email, "a sufficiently long password", "ADMIN"));
        verifyNoInteractions(dataSource);
    }

    @Test
    void rejectsUnknownRole() {
        assertThrows(IllegalArgumentException.class,
                () -> accounts.create("alice@example.test", "a sufficiently long password", "OWNER"));
        verifyNoInteractions(dataSource);
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource(value = {
            "admin@example.test|''",
            "''|a sufficiently long password",
            "'   '|a sufficiently long password"
    }, delimiter = '|')
    void bootstrapRejectsIncompleteSettingsBeforeDatabaseAccess(String email, String password) {
        var error = assertThrows(IllegalArgumentException.class,
                () -> new AdminBootstrap(accounts, dataSource, email, password).run(null));
        assertEquals("Set both BOOTSTRAP_ADMIN_EMAIL and BOOTSTRAP_ADMIN_PASSWORD, or neither.",
                error.getMessage());
        verifyNoInteractions(dataSource);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   "})
    void bootstrapDoesNothingWithoutExplicitCredentials(String email) {
        assertDoesNotThrow(() -> new AdminBootstrap(accounts, dataSource, email, "").run(null));
        verifyNoInteractions(dataSource);
    }
}
