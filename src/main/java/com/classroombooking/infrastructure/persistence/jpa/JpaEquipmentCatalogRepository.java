package com.classroombooking.infrastructure.persistence.jpa;

import com.classroombooking.application.equipment.EquipmentAlreadyExistsException;
import com.classroombooking.application.persistence.PersistenceException;
import com.classroombooking.domain.model.Equipment;
import com.classroombooking.domain.repository.EquipmentCatalogRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.Locale;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class JpaEquipmentCatalogRepository implements EquipmentCatalogRepository {
    private static final long CATALOG_WRITE_LOCK = 743_219_584L;
    @PersistenceContext private EntityManager entityManager;

    @Override @Transactional
    public Equipment create(Equipment equipment) {
        try {
            // Serialize catalog creation, including the case-insensitive check against legacy names.
            entityManager.createNativeQuery("select pg_advisory_xact_lock(:key)")
                    .setParameter("key", CATALOG_WRITE_LOCK).getResultList();
            boolean duplicate = entityManager.createQuery("select e.name from EquipmentEntity e", String.class)
                    .getResultList().stream().anyMatch(name -> name.strip().toUpperCase(Locale.ROOT).equals(equipment.name()));
            if (duplicate) throw new EquipmentAlreadyExistsException();
            entityManager.persist(new EquipmentEntity(equipment.id(), equipment.name()));
            entityManager.flush();
            return equipment;
        } catch (EquipmentAlreadyExistsException duplicate) {
            throw duplicate;
        } catch (RuntimeException failure) {
            for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
                if (cause instanceof ConstraintViolationException violation && "23505".equals(violation.getSQLState())) {
                    throw new EquipmentAlreadyExistsException();
                }
            }
            throw new PersistenceException("Equipment could not be saved. Please try again.", failure);
        }
    }
}
