package com.classroombooking.application.booking;

import com.classroombooking.domain.model.Booking;
import com.classroombooking.domain.model.BookingRequest;
import com.classroombooking.domain.model.BookingUser;
import com.classroombooking.domain.model.Classroom;
import com.classroombooking.domain.repository.BookingRepository;
import com.classroombooking.domain.repository.BookingUserRepository;
import com.classroombooking.domain.repository.ClassroomRepository;
import com.classroombooking.domain.repository.CustomerRepository;

import java.time.Clock;
import java.time.ZoneId;
import java.util.Objects;
import java.util.UUID;

/** Coordinates booking validation, identity links, conflict checks, and persistence. */
public final class BookingService {
    private final BookingRepository bookingRepository;
    private final BookingUserRepository bookingUserRepository;
    private final ClassroomRepository classroomRepository;
    private final CustomerRepository customerRepository;
    private final Clock clock;

    public BookingService(BookingRepository bookingRepository,
                          BookingUserRepository bookingUserRepository,
                          ClassroomRepository classroomRepository,
                          CustomerRepository customerRepository) {
        this(bookingRepository, bookingUserRepository, classroomRepository, customerRepository, Clock.system(ZoneId.of("Europe/Stockholm")));
    }

    public BookingService(BookingRepository bookingRepository,
                          BookingUserRepository bookingUserRepository,
                          ClassroomRepository classroomRepository,
                          CustomerRepository customerRepository,
                          Clock clock) {
        this.bookingRepository = Objects.requireNonNull(bookingRepository);
        this.bookingUserRepository = Objects.requireNonNull(bookingUserRepository);
        this.classroomRepository = Objects.requireNonNull(classroomRepository);
        this.customerRepository = Objects.requireNonNull(customerRepository);
        this.clock = Objects.requireNonNull(clock);
    }

    public Booking createBooking(BookingRequest request) {
        return createBooking(request, null);
    }

    public Booking createBooking(BookingRequest request, String createdByUsername) {
        Objects.requireNonNull(request, "request");
        if (request.startsAt().toInstant().isBefore(clock.instant())) {
            throw new IllegalArgumentException("Booking start must not be in the past.");
        }
        var customer = customerRepository.findById(request.customerId())
                .orElseThrow(() -> new IllegalArgumentException("Select a registered customer."));
        Classroom classroom = classroomRepository.findById(request.classroomId())
                .orElseThrow(() -> new IllegalArgumentException("Select an existing classroom."));
        if (!classroom.meetsRequirements(request.requirements())) {
            throw new IllegalArgumentException("The selected classroom does not meet the requirements.");
        }
        if (!bookingRepository.findOverlapping(classroom.id(), request.startsAt(), request.endsAt()).isEmpty()) {
            throw new BookingDuplicateException("The selected classroom is already booked for that time.");
        }

        BookingUser bookingUser = bookingUserRepository.findByEmail(request.bookingUserEmail())
                .orElseGet(() -> new BookingUser(
                        UUID.randomUUID(), request.bookingUserName(), request.bookingUserEmail()));
        Booking booking = new Booking(UUID.randomUUID(), customer.id(), bookingUser.id(), classroom.id(),
                request.startsAt(), request.endsAt(), request.comments(), createdByUsername);
        return bookingRepository.save(booking, bookingUser);
    }
}
