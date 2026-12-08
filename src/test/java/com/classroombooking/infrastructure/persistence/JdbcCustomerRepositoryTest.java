package com.classroombooking.infrastructure.persistence;

import com.classroombooking.application.persistence.PersistenceException;
import com.classroombooking.domain.model.IndividualCustomer;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.UUID;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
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
    void missingDeleteIsAClientErrorAndClosesJdbcResources() throws Exception {
        Connection connection = mock(Connection.class);
        PreparedStatement statement = mock(PreparedStatement.class);
        when(connection.prepareStatement(anyString())).thenReturn(statement);
        when(statement.executeUpdate()).thenReturn(0);
        var repository = new JdbcCustomerRepository(() -> connection);

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> repository.deleteById(UUID.randomUUID()));

        assertEquals("Customer was not found.", error.getMessage());
        verify(statement).close();
        verify(connection).close();
    }

    @Test
    void duplicateEmailOnUpdateIsAClientErrorAndKeepsSqlCause() throws Exception {
        Connection connection = mock(Connection.class);
        PreparedStatement statement = mock(PreparedStatement.class);
        SQLException duplicate = new SQLException("private constraint details", "23505");
        when(connection.prepareStatement(anyString())).thenReturn(statement);
        when(statement.executeUpdate()).thenThrow(duplicate);
        var repository = new JdbcCustomerRepository(() -> connection);

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> repository.update(new IndividualCustomer(UUID.randomUUID(), "Alice", "alice@example.test")));

        assertEquals("An account with that email already exists.", error.getMessage());
        assertSame(duplicate, error.getCause());
        verify(statement).close();
        verify(connection).close();
    }

    @Test
    void unexpectedSqlFailureRemainsASafePersistenceError() throws Exception {
        Connection connection = mock(Connection.class);
        SQLException failure = new SQLException("private database details", "08006");
        when(connection.prepareStatement(anyString())).thenThrow(failure);
        var repository = new JdbcCustomerRepository(() -> connection);

        Logger logger = Logger.getLogger(JdbcCustomerRepository.class.getName());
        Level previousLevel = logger.getLevel();
        List<LogRecord> records = new ArrayList<>();
        Handler capture = new Handler() {
            @Override public void publish(LogRecord record) { records.add(record); }
            @Override public void flush() { }
            @Override public void close() { }
        };
        logger.setLevel(Level.INFO);
        logger.addHandler(capture);
        try {
            PersistenceException error = assertThrows(PersistenceException.class,
                    () -> repository.update(new IndividualCustomer(UUID.randomUUID(), "Alice", "alice@example.test")));

            assertEquals("Customer could not be updated. Please try again.", error.getMessage());
            assertSame(failure, error.getCause());
            assertTrue(records.stream().anyMatch(record -> record.getLevel().intValue() >= Level.WARNING.intValue()
                    && record.getThrown() == failure), "SQL diagnostics must be visible at the normal INFO threshold");
            verify(connection).close();
        } finally {
            logger.removeHandler(capture);
            logger.setLevel(previousLevel);
        }
    }
}
