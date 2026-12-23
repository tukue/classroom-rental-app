package com.classroombooking.infrastructure.persistence.jpa;

import com.classroombooking.application.persistence.ConcurrentUpdateException;
import com.classroombooking.application.persistence.PersistenceException;
import com.classroombooking.domain.model.Customer;
import com.classroombooking.domain.repository.CustomerRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class JpaCustomerRepository implements CustomerRepository {
    @PersistenceContext private EntityManager entityManager;

    @Override
    @Transactional
    public Customer save(Customer customer) {
        CustomerEntity entity = JpaMappings.customerEntity(customer);
        try {
            entityManager.persist(entity);
            entityManager.flush();
            entityManager.refresh(entity);
            return JpaMappings.customer(entity);
        } catch (RuntimeException exception) {
            if (hasSqlState(exception, "23505")) {
                throw new IllegalArgumentException("An account with that email already exists.", exception);
            }
            throw new PersistenceException("Customer could not be saved. Please try again.", exception);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Customer> findById(UUID customerId) {
        return Optional.ofNullable(entityManager.find(CustomerEntity.class, customerId)).map(JpaMappings::customer);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Customer> findAll() {
        return entityManager.createQuery("select c from CustomerEntity c order by c.name", CustomerEntity.class)
                .getResultList().stream().map(JpaMappings::customer).toList();
    }

    @Override
    @Transactional
    public void update(Customer customer) {
        CustomerEntity entity = entityManager.find(CustomerEntity.class, customer.id());
        if (entity == null) throw new IllegalArgumentException("Customer was not found.");
        CustomerEntity values = JpaMappings.customerEntity(customer);
        entity.customerType = values.customerType;
        entity.name = values.name;
        entity.email = values.email;
        try {
            entityManager.flush();
        } catch (RuntimeException exception) {
            if (isOptimisticLockFailure(exception)) throw new ConcurrentUpdateException(exception);
            if (hasSqlState(exception, "23505")) {
                throw new IllegalArgumentException("An account with that email already exists.", exception);
            }
            throw new PersistenceException("Customer could not be updated. Please try again.", exception);
        }
    }

    @Override
    @Transactional
    public void deleteById(UUID customerId) {
        CustomerEntity entity = entityManager.find(CustomerEntity.class, customerId);
        if (entity == null) throw new IllegalArgumentException("Customer was not found.");
        try {
            entityManager.remove(entity);
            entityManager.flush();
        } catch (RuntimeException exception) {
            if (isOptimisticLockFailure(exception)) throw new ConcurrentUpdateException(exception);
            throw new PersistenceException("Customer could not be deleted. Please try again.", exception);
        }
    }

    private static boolean hasSqlState(Throwable exception, String sqlState) {
        for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
            if (cause instanceof org.hibernate.exception.ConstraintViolationException violation
                    && violation.getSQLException() != null
                    && sqlState.equals(violation.getSQLException().getSQLState())) return true;
        }
        return false;
    }

    private static boolean isOptimisticLockFailure(Throwable exception) {
        for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
            if (cause instanceof jakarta.persistence.OptimisticLockException
                    || cause instanceof org.springframework.dao.OptimisticLockingFailureException) return true;
        }
        return false;
    }
}
