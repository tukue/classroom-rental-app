package com.classroombooking.infrastructure.persistence.jpa;

import com.classroombooking.domain.model.Equipment;
import com.classroombooking.domain.repository.EquipmentRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.List;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class JpaEquipmentRepository implements EquipmentRepository {
    @PersistenceContext private EntityManager entityManager;

    @Override
    @Transactional(readOnly = true)
    public List<Equipment> findAll() {
        return entityManager.createQuery("select e from EquipmentEntity e order by e.name", EquipmentEntity.class)
                .getResultList().stream().map(JpaMappings::equipment).toList();
    }
}
