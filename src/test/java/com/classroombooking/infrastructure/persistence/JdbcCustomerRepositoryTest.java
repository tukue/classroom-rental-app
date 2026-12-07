package com.classroombooking.infrastructure.persistence;

import com.classroombooking.application.persistence.PersistenceException;
import com.classroombooking.domain.model.IndividualCustomer;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.UUID;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class JdbcCustomerRepositoryTest {
    @Test
    void missingUpdateIsAClientErrorAndClosesJdbcResources() throws Exception {
        Connection connection = mock(Connection.class);
        PreparedStatement statement = mock(PreparedStatement.class);
        when(connection.prepareStatement(anyString())).thenReturn(statement);
        when(statement.executeUpdate()).thenReturn(0);
        var repository = new JdbcCustomerRepository(() -> connection);

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> repository.update(new IndividualCustomer(UUID.randomUUID(), "Alice", "alice@example.test")));

        assertEquals("Customer was not found.", error.getMessage());
        verify(statement).close();
        verify(connection).close();
    }

    @Test
    void unexpectedSqlFailureRemainsASafePersistenceError() throws Exception {
        Connection connection = mock(Connection.class);
        SQLException failure = new SQLException("private database details", "08006");
        when(connection.prepareStatement(anyString())).thenThrow(failure);
        var repository = new JdbcCustomerRepository(() -> connection);

        PersistenceException error = assertThrows(PersistenceException.class,
                () -> repository.update(new IndividualCustomer(UUID.randomUUID(), "Alice", "alice@example.test")));

        assertEquals("Customer could not be updated. Please try again.", error.getMessage());
        assertSame(failure, error.getCause());
        verify(connection).close();
    }
}
