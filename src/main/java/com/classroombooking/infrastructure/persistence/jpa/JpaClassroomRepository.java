package com.classroombooking.infrastructure.persistence.jpa;

import com.classroombooking.application.classroom.ClassroomInUseException;
import com.classroombooking.application.classroom.ClassroomNotFoundException;
import com.classroombooking.application.persistence.ConcurrentUpdateException;
import com.classroombooking.application.persistence.PersistenceException;
import com.classroombooking.domain.model.Classroom;
import com.classroombooking.domain.repository.ClassroomRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class JpaClassroomRepository implements ClassroomRepository {
    @PersistenceContext private EntityManager entityManager;

    @Override
    @Transactional
    public Classroom save(Classroom classroom) {
        ClassroomEntity entity = new ClassroomEntity(classroom.id(), classroom.name(),
                classroom.seatingCapacity(), classroom.accessible());
        try {
            replaceEquipment(entity, classroom);
            entityManager.persist(entity);
            entityManager.flush();
            return JpaMappings.classroom(entity);
        } catch (RuntimeException exception) {
            throw translateWriteFailure(exception);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Classroom> findById(UUID classroomId) {
        return entityManager.createQuery("select distinct c from ClassroomEntity c "
                        + "left join fetch c.equipment where c.id = :id", ClassroomEntity.class)
                .setParameter("id", classroomId).getResultStream().findFirst().map(JpaMappings::classroom);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Classroom> findAll() {
        return entityManager.createQuery("select distinct c from ClassroomEntity c "
                        + "left join fetch c.equipment order by c.name", ClassroomEntity.class)
                .getResultList().stream().map(JpaMappings::classroom).toList();
    }

    @Override
    @Transactional
    public void update(Classroom classroom) {
        ClassroomEntity entity = entityManager.find(ClassroomEntity.class, classroom.id());
        if (entity == null) throw new ClassroomNotFoundException();
        entity.name = classroom.name();
        entity.seatingCapacity = classroom.seatingCapacity();
        entity.accessible = classroom.accessible();
        try {
            replaceEquipment(entity, classroom);
            entityManager.flush();
        } catch (RuntimeException exception) {
            throw translateWriteFailure(exception);
        }
    }

    private void replaceEquipment(ClassroomEntity entity, Classroom classroom) {
        entity.equipment.clear();
        classroom.equipment().forEach(item -> {
            EquipmentEntity equipment = entityManager.find(EquipmentEntity.class, item.id());
            if (equipment == null) throw new IllegalArgumentException("Selected equipment is no longer available.");
            entity.equipment.add(equipment);
        });
    }

    @Override
    @Transactional
    public void deleteById(UUID classroomId) {
        ClassroomEntity entity = entityManager.find(ClassroomEntity.class, classroomId);
        if (entity == null) throw new ClassroomNotFoundException();
        try {
            entityManager.remove(entity);
            entityManager.flush();
        } catch (RuntimeException exception) {
            if (isOptimisticLockFailure(exception)) throw new ConcurrentUpdateException(exception);
            if (hasSqlState(exception, "23503")) throw new ClassroomInUseException();
            throw new PersistenceException("Unable to delete the classroom.", exception);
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

    private static RuntimeException translateWriteFailure(RuntimeException exception) {
        if (isOptimisticLockFailure(exception)) return new ConcurrentUpdateException(exception);
        if (hasSqlState(exception, "23505")) {
            return new IllegalArgumentException("A classroom with that name already exists.", exception);
        }
        if (hasSqlState(exception, "23503")) {
            return new IllegalArgumentException("Selected equipment is no longer available.", exception);
        }
        return exception instanceof IllegalArgumentException ? exception
                : new PersistenceException("Unable to save the classroom.", exception);
    }

    private static boolean isOptimisticLockFailure(Throwable exception) {
        for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
            if (cause instanceof jakarta.persistence.OptimisticLockException
                    || cause instanceof org.springframework.dao.OptimisticLockingFailureException) return true;
        }
        return false;
    }
}
