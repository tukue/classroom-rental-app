package com.classroombooking.infrastructure.persistence.jpa;

import com.classroombooking.application.persistence.ConcurrentUpdateException;
import com.classroombooking.domain.model.Classroom;
import com.classroombooking.domain.model.IndividualCustomer;
import jakarta.persistence.EntityManager;
import jakarta.persistence.OptimisticLockException;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class JpaOptimisticLockRepositoryTest {
    private final EntityManager entityManager = mock(EntityManager.class);

    @Test
    void customerUpdateTranslatesOptimisticLockFailure() {
        UUID id = UUID.randomUUID();
        when(entityManager.find(CustomerEntity.class, id))
                .thenReturn(new CustomerEntity(id, "Existing", "existing@example.test", "INDIVIDUAL"));
        doThrow(new OptimisticLockException("stale customer version")).when(entityManager).flush();
        JpaCustomerRepository repository = new JpaCustomerRepository();
        ReflectionTestUtils.setField(repository, "entityManager", entityManager);

        assertThrows(ConcurrentUpdateException.class, () -> repository.update(
                new IndividualCustomer(id, "Updated", "existing@example.test", 1)));
    }

    @Test
    void classroomUpdateTranslatesOptimisticLockFailure() {
        UUID id = UUID.randomUUID();
        when(entityManager.find(ClassroomEntity.class, id))
                .thenReturn(new ClassroomEntity(id, "Room", 10, true));
        doThrow(new OptimisticLockException("stale classroom version")).when(entityManager).flush();
        JpaClassroomRepository repository = new JpaClassroomRepository();
        ReflectionTestUtils.setField(repository, "entityManager", entityManager);

        assertThrows(ConcurrentUpdateException.class, () -> repository.update(
                new Classroom(id, "Room", 12, Set.of(), true)));
    }
}
