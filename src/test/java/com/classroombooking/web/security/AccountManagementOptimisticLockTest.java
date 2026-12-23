package com.classroombooking.web.security;

import com.classroombooking.application.persistence.ConcurrentUpdateException;
import jakarta.persistence.EntityManager;
import jakarta.persistence.OptimisticLockException;
import jakarta.persistence.Query;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AccountManagementOptimisticLockTest {
    @Test
    void translatesConcurrentStaffAccountUpdate() {
        AccountStore accounts = mock(AccountStore.class);
        EntityManager entityManager = mock(EntityManager.class);
        AccountManagementService management = new AccountManagementService(accounts, mock(SessionRegistry.class));
        ReflectionTestUtils.setField(management, "entityManager", entityManager);
        Query lock = mock(Query.class);
        when(entityManager.createNativeQuery(anyString())).thenReturn(lock);
        when(lock.setParameter(anyString(), any())).thenReturn(lock);
        when(accounts.status("staff@example.test")).thenReturn(new AccountStore.AccountStatus("STAFF", true));
        doThrow(new OptimisticLockException("stale staff account version")).when(entityManager).flush();

        assertThrows(ConcurrentUpdateException.class,
                () -> management.setEnabled("staff@example.test", true, "admin@example.test"));
    }
}
