package com.classroombooking.application.booking;

import com.classroombooking.domain.model.*;
import com.classroombooking.domain.repository.*;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class BookingSeriesServiceTest {
    final BookingService bookings = mock(BookingService.class);
    final BookingSeriesRepository repository = mock(BookingSeriesRepository.class);
    final BookingLifecycleRepository lifecycle = mock(BookingLifecycleRepository.class);
    final OffsetDateTime start = OffsetDateTime.parse("2027-01-01T10:00:00Z");
    final UUID id = UUID.randomUUID();
    final BookingSeriesService service = new BookingSeriesService(bookings, repository, lifecycle,
            Clock.fixed(start.minusDays(1).toInstant(), ZoneOffset.UTC));
    final RecurrenceRule rule = new RecurrenceRule(RecurrenceRule.Frequency.DAILY, 3, "UTC");
    final BookingRequest request = new BookingRequest(id, "Alice", "alice@example.test", id, start,
            start.plusHours(1), new RoomRequirements(1, Set.of(), false), "recurring");

    @Test void createsAllOccurrencesWithActorAndMembership() {
        when(bookings.createBooking(any(), eq("operator"))).thenAnswer(call -> {
            BookingRequest r = call.getArgument(0);
            return new Booking(UUID.randomUUID(), id, id, id, r.startsAt(), r.endsAt(), r.comments());
        });
        var result = service.create(request, rule, "operator");
        assertEquals(3, result.bookingIds().size());
        verify(repository).save(result);
        verify(bookings, times(3)).createBooking(any(), eq("operator"));
    }

    @Test void rejectsPastSeriesBeforeAnyPersistenceWrites() {
        var reservations = mock(BookingRepository.class);
        var users = mock(BookingUserRepository.class);
        var rooms = mock(ClassroomRepository.class);
        var customers = mock(CustomerRepository.class);
        var clock = Clock.fixed(start.toInstant(), ZoneOffset.UTC);
        var realBookings = new BookingService(reservations, users, rooms, customers, clock);
        var realSeries = new BookingSeriesService(realBookings, repository, lifecycle, clock);
        for (var past : List.of(start.minusDays(1), start.minusNanos(1),
                start.minusMinutes(1).withOffsetSameInstant(ZoneOffset.ofHours(1)))) {
            var pastRequest = new BookingRequest(id, "Alice", "alice@example.test", id, past,
                    past.plusHours(1), request.requirements(), "recurring");
            var failure = assertThrows(IllegalArgumentException.class,
                    () -> realSeries.create(pastRequest, rule, "operator"));
            assertEquals("Booking start must not be in the past.", failure.getMessage());
        }
        verifyNoInteractions(reservations, users, rooms, customers, repository, lifecycle);
    }

    @Test void stopsOnConflict() {
        when(bookings.createBooking(any(), anyString())).thenThrow(new BookingDuplicateException("conflict"));
        assertThrows(BookingDuplicateException.class, () -> service.create(request, rule, "operator"));
        verifyNoInteractions(repository);
    }

    @Test void cancelsOnlyActiveOccurrencesAtOrAfterCutoff() {
        List<UUID> ids = java.util.stream.IntStream.range(0, 4).mapToObj(i -> UUID.randomUUID()).toList();
        var series = new BookingSeries(id, rule, ids);
        when(repository.get(id)).thenReturn(series);
        for (int i = 0; i < ids.size(); i++) {
            var booking = new Booking(ids.get(i), id, id, id, start.plusDays(i), start.plusDays(i).plusHours(1), "");
            when(lifecycle.get(ids.get(i))).thenReturn(new BookingRevision(booking, i == 2 ? "CANCELLED" : "ACTIVE",
                    2, "CREATED", "operator", start));
        }
        assertEquals(series, service.get(id));
        assertEquals(2, service.cancelFuture(id, start.plusDays(1), "operator"));
        verify(lifecycle).cancel(ids.get(1), 2, "operator");
        verify(lifecycle).cancel(ids.get(3), 2, "operator");
        verify(lifecycle, never()).cancel(eq(ids.get(0)), anyLong(), anyString());
        verify(lifecycle, never()).cancel(eq(ids.get(2)), anyLong(), anyString());
    }

    @Test void validatesOperatorAndCutoff() {
        for (String actor : new String[]{null, ""}) {
            assertThrows(IllegalArgumentException.class, () -> service.create(request, rule, actor));
            assertThrows(IllegalArgumentException.class, () -> service.cancelFuture(id, start, actor));
        }
        assertThrows(IllegalArgumentException.class, () -> service.cancelFuture(id, null, "operator"));
        assertThrows(IllegalArgumentException.class, () -> service.cancelFuture(id, start.minusDays(2), "operator"));
        verifyNoInteractions(repository, lifecycle, bookings);
    }
}
