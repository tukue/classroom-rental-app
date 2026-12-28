package com.classroombooking.infrastructure.persistence.jpa;

import com.classroombooking.domain.model.Booking;
import com.classroombooking.domain.repository.BookingAvailabilityRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.time.OffsetDateTime;
import java.util.List;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class JpaBookingAvailabilityRepository implements BookingAvailabilityRepository {
    @PersistenceContext private EntityManager entityManager;

    @Override
    @Transactional(readOnly = true)
    public List<Booking> findOverlapping(OffsetDateTime startsAt, OffsetDateTime endsAt) {
        return entityManager.createQuery("select b from BookingEntity b where b.status = 'ACTIVE' and b.startsAt < :endsAt "
                        + "and b.endsAt > :startsAt", BookingEntity.class)
                .setParameter("startsAt", startsAt).setParameter("endsAt", endsAt)
                .getResultList().stream().map(JpaMappings::booking).toList();
    }
}
