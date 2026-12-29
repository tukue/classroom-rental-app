package com.classroombooking.infrastructure.persistence.jpa;

import com.classroombooking.application.booking.BookingNotFoundException;
import com.classroombooking.domain.model.*;
import com.classroombooking.domain.repository.BookingSeriesRepository;
import jakarta.persistence.*;
import java.util.UUID;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class JpaBookingSeriesRepository implements BookingSeriesRepository {
    @PersistenceContext private EntityManager entityManager;

    @Override @Transactional
    public void save(BookingSeries series) {
        BookingSeriesEntity entity = new BookingSeriesEntity();
        entity.id = series.id();
        entity.frequency = series.recurrence().frequency().name();
        entity.count = series.recurrence().count();
        entity.timeZone = series.recurrence().timeZone();
        entity.bookingIds.addAll(series.bookingIds());
        entityManager.persist(entity);
        entityManager.flush();
    }

    @Override @Transactional(readOnly = true)
    public BookingSeries get(UUID id) {
        BookingSeriesEntity entity = entityManager.find(BookingSeriesEntity.class, id);
        if (entity == null) throw new BookingNotFoundException();
        return new BookingSeries(entity.id, new RecurrenceRule(RecurrenceRule.Frequency.valueOf(entity.frequency),
                entity.count, entity.timeZone), entity.bookingIds);
    }
}
