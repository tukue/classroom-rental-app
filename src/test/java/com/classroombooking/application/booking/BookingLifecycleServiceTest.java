package com.classroombooking.application.booking;

import com.classroombooking.domain.repository.BookingLifecycleRepository;
import java.time.*;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class BookingLifecycleServiceTest {
    private final BookingLifecycleRepository repository = mock(BookingLifecycleRepository.class);
    private final OffsetDateTime start = OffsetDateTime.parse("2027-01-04T09:00:00Z");
    private final UUID id = UUID.randomUUID();
    private final BookingLifecycleService service = new BookingLifecycleService(repository,
            Clock.fixed(start.toInstant(), ZoneOffset.UTC));

    @Test void delegatesReadsAndValidWritesWithOperatorAndVersion() {
        service.get(id);
        service.history(id);
        service.cancel(id, 3, "staff");
        service.reschedule(id, 3, id, start, start.plusHours(1), "staff");
        verify(repository).get(id);
        verify(repository).history(id);
        verify(repository).cancel(id, 3, "staff");
        verify(repository).reschedule(id, 3, id, start, start.plusHours(1), "staff");
    }

    @Test void rejectsInvalidIdentityVersionAndOperator() {
        assertThrows(IllegalArgumentException.class, () -> service.cancel(null, 0, "staff"));
        assertThrows(IllegalArgumentException.class, () -> service.cancel(id, -1, "staff"));
        assertThrows(IllegalArgumentException.class, () -> service.cancel(id, 0, null));
        assertThrows(IllegalArgumentException.class, () -> service.cancel(id, 0, " "));
        assertThrows(NullPointerException.class, () -> service.get(null));
        assertThrows(NullPointerException.class, () -> service.history(null));
        verifyNoInteractions(repository);
    }

    @Test void rejectsMissingReversedEmptyAndPastIntervals() {
        assertThrows(IllegalArgumentException.class, () -> service.reschedule(id, 0, null, start, start.plusHours(1), "staff"));
        assertThrows(IllegalArgumentException.class, () -> service.reschedule(id, 0, id, null, start, "staff"));
        assertThrows(IllegalArgumentException.class, () -> service.reschedule(id, 0, id, start, null, "staff"));
        assertThrows(IllegalArgumentException.class, () -> service.reschedule(id, 0, id, start, start, "staff"));
        assertThrows(IllegalArgumentException.class, () -> service.reschedule(id, 0, id, start, start.minusHours(1), "staff"));
        assertThrows(IllegalArgumentException.class, () -> service.reschedule(id, 0, id, start.minusSeconds(1), start, "staff"));
        verifyNoInteractions(repository);
    }
}
