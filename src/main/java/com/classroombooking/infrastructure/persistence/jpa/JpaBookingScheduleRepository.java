package com.classroombooking.infrastructure.persistence.jpa;

import com.classroombooking.domain.model.Booking;
import com.classroombooking.domain.repository.BookingScheduleRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class JpaBookingScheduleRepository implements BookingScheduleRepository {
    @PersistenceContext private EntityManager entityManager;

    @Override
    @Transactional(readOnly = true)
    public List<Booking> findAllUpcoming(OffsetDateTime from) {
        return upcoming("", null, from);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Booking> findUpcomingByClassroom(UUID classroomId, OffsetDateTime from) {
        return upcoming(" and b.classroomId = :id", classroomId, from);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Booking> findUpcomingByCustomer(UUID customerId, OffsetDateTime from) {
        return upcoming(" and b.customerId = :id", customerId, from);
    }

    private List<Booking> upcoming(String scope, UUID id, OffsetDateTime from) {
        var query = entityManager.createQuery("select b from BookingEntity b where b.status = 'ACTIVE' and b.startsAt >= :from" + scope
                        + " order by b.startsAt", BookingEntity.class).setParameter("from", from);
        if (id != null) query.setParameter("id", id);
        return query.getResultList().stream().map(JpaMappings::booking).toList();
    }
}
