package com.classroombooking.infrastructure.persistence.jpa;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.OptimisticLockException;
import java.util.UUID;
import java.util.function.Consumer;
import org.hibernate.StaleStateException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Verifies that JPA @Version prevents concurrent updates from silently overwriting one another. */
@EnabledIfSystemProperty(named = "db.integration", matches = "true")
@SpringBootTest(classes = com.classroombooking.web.ClassroomBookingWebApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.MOCK,
        properties = "app.database.seed-demo=false")
class JpaOptimisticLockIntegrationTest {
    @Autowired private EntityManagerFactory entityManagerFactory;

    @Test
    void rejectsStaleCustomerClassroomAndStaffAccountWrites() {
        UUID customerId = UUID.randomUUID();
        UUID classroomId = UUID.randomUUID();
        String accountName = "optimistic-" + UUID.randomUUID() + "@example.test";
        create(new CustomerEntity(customerId, "Versioned customer", accountName, "INDIVIDUAL"));
        create(new ClassroomEntity(classroomId, "Versioned room " + classroomId, 10, true));
        create(new StaffAccountEntity(accountName, "{bcrypt}not-used", "STAFF", true));

        try {
            assertStaleWrite(CustomerEntity.class, customerId, customer -> customer.name = "First writer",
                    customer -> customer.name = "Stale writer");
            assertStaleWrite(ClassroomEntity.class, classroomId, room -> room.seatingCapacity = 12,
                    room -> room.seatingCapacity = 14);
            assertStaleWrite(StaffAccountEntity.class, accountName, account -> account.setEnabled(false),
                    account -> account.setEnabled(false));
        } finally {
            remove(StaffAccountEntity.class, accountName);
            remove(ClassroomEntity.class, classroomId);
            remove(CustomerEntity.class, customerId);
        }
    }

    private <T> void assertStaleWrite(Class<T> type, Object id, Consumer<T> firstWrite, Consumer<T> staleWrite) {
        EntityManager first = entityManagerFactory.createEntityManager();
        EntityManager stale = entityManagerFactory.createEntityManager();
        var firstTransaction = first.getTransaction();
        var staleTransaction = stale.getTransaction();
        firstTransaction.begin();
        staleTransaction.begin();
        try {
            T staleEntity = stale.find(type, id);
            T firstEntity = first.find(type, id);
            firstWrite.accept(firstEntity);
            first.flush();
            firstTransaction.commit();

            staleWrite.accept(staleEntity);
            RuntimeException failure = assertThrows(RuntimeException.class, stale::flush);
            assertTrue(hasOptimisticLockCause(failure), "stale write should fail with an optimistic-lock error");
        } finally {
            if (firstTransaction.isActive()) firstTransaction.rollback();
            if (staleTransaction.isActive()) staleTransaction.rollback();
            first.close();
            stale.close();
        }
    }

    private <T> void create(T entity) {
        EntityManager manager = entityManagerFactory.createEntityManager();
        try {
            manager.getTransaction().begin();
            manager.persist(entity);
            manager.getTransaction().commit();
        } finally {
            if (manager.getTransaction().isActive()) manager.getTransaction().rollback();
            manager.close();
        }
    }

    private <T> void remove(Class<T> type, Object id) {
        EntityManager manager = entityManagerFactory.createEntityManager();
        try {
            manager.getTransaction().begin();
            T entity = manager.find(type, id);
            if (entity != null) manager.remove(entity);
            manager.getTransaction().commit();
        } finally {
            if (manager.getTransaction().isActive()) manager.getTransaction().rollback();
            manager.close();
        }
    }

    private static boolean hasOptimisticLockCause(Throwable failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof OptimisticLockException || cause instanceof StaleStateException) return true;
        }
        return false;
    }
}
