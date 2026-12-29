package com.classroombooking.web;

import org.junit.jupiter.api.BeforeEach;
import java.time.Instant;
import java.time.Clock;

import com.classroombooking.domain.model.Booking;
import com.classroombooking.application.classroom.ClassroomNotFoundException;
import com.classroombooking.application.classroom.ClassroomInUseException;
import static org.mockito.Mockito.doThrow;
import com.classroombooking.domain.model.Classroom;
import com.classroombooking.domain.model.CompanyCustomer;
import com.classroombooking.domain.model.Equipment;
import com.classroombooking.domain.model.IndividualCustomer;
import com.classroombooking.infrastructure.database.ConnectionFactory;
import com.classroombooking.infrastructure.database.DatabaseInitializer;
import com.classroombooking.domain.repository.BookingAvailabilityRepository;
import com.classroombooking.domain.repository.BookingRepository;
import com.classroombooking.domain.repository.BookingScheduleRepository;
import com.classroombooking.domain.repository.BookingUserRepository;
import com.classroombooking.domain.repository.ClassroomRepository;
import com.classroombooking.domain.repository.CustomerRepository;
import com.classroombooking.domain.repository.EquipmentRepository;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import java.util.stream.Stream;
import javax.sql.DataSource;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.classroombooking.application.persistence.ConcurrentUpdateException;
import com.classroombooking.application.persistence.PersistenceException;
import static org.mockito.Mockito.verifyNoInteractions;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import com.classroombooking.web.security.AccountStore;
import com.classroombooking.web.security.AccountManagementService;
import com.classroombooking.web.security.AdminBootstrap;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultMatcher;
import static org.junit.jupiter.api.Assertions.assertEquals;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Web-layer tests with mocked persistence ports; no database required. */
@SpringBootTest(properties =
        {"spring.autoconfigure.exclude=org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration,"
                + "org.springframework.boot.autoconfigure.data.jpa.JpaRepositoriesAutoConfiguration",
                "app.jpa.require-entity-manager-factory=false"})
@AutoConfigureMockMvc(addFilters = false)
class WebApiTest {
    @ParameterizedTest
    @ValueSource(strings = {"2026-11-30T23:59:59Z", "2026-12-07T12:00:00+01:00", "2026-12-08T13:00:00+01:00"})
    void rejectsPastBookingBeforeAccessingCustomerOrBookingRepositories(String startsAt) throws Exception {
        when(bookingClock.instant()).thenReturn(Instant.parse("2026-12-09T10:00:00Z"));
        when(equipmentRepository.findAll()).thenReturn(List.of(PROJECTOR));
        var body = new ObjectMapper().readTree(bookingJson(UUID.randomUUID(), UUID.randomUUID()));
        ((com.fasterxml.jackson.databind.node.ObjectNode) body)
                .put("startsAt", startsAt)
                .put("endsAt", "2026-12-08T13:30:00+01:00");

        mockMvc.perform(post("/api/bookings").contentType(MediaType.APPLICATION_JSON).content(body.toString()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Booking start must not be in the past."));
        verifyNoInteractions(customerRepository, classroomRepository, bookingRepository, bookingUserRepository);
    }

    @MockitoBean
    private Clock bookingClock;

    @BeforeEach
    void freezeBookingClock() {
        when(bookingClock.getZone()).thenReturn(java.time.ZoneId.of("Europe/Stockholm"));
        when(bookingClock.instant())
                .thenReturn(Instant.parse("2026-12-01T00:00:00Z"));
    }


    private static final Equipment PROJECTOR = new Equipment(
            UUID.fromString("00000000-0000-0000-0000-000000000001"), "PROJECTOR");
    private static final Equipment WHITEBOARD = new Equipment(
            UUID.fromString("00000000-0000-0000-0000-000000000002"), "WHITEBOARD");
    private static final OffsetDateTime START = OffsetDateTime.parse("2027-01-04T09:00:00Z");
    private static final OffsetDateTime END = OffsetDateTime.parse("2027-01-04T11:00:00Z");

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ConnectionFactory connectionFactory;

    @MockitoBean
    private DataSource dataSource;

    @MockitoBean
    private DatabaseInitializer databaseInitializer;

    @MockitoBean
    private AccountStore accountStore;

    @MockitoBean
    private AccountManagementService accountManagementService;

    @MockitoBean
    private AdminBootstrap adminBootstrap;

    @MockitoBean
    private CustomerRepository customerRepository;

    @MockitoBean
    private ClassroomRepository classroomRepository;

    @MockitoBean
    private EquipmentRepository equipmentRepository;

    @MockitoBean
    private com.classroombooking.domain.repository.EquipmentCatalogRepository equipmentCatalogRepository;

    @MockitoBean
    private BookingRepository bookingRepository;

    @MockitoBean
    private com.classroombooking.domain.repository.BookingLifecycleRepository bookingLifecycleRepository;

    @MockitoBean
    private com.classroombooking.domain.repository.BookingSeriesRepository bookingSeriesRepository;

    @MockitoBean
    private BookingScheduleRepository bookingScheduleRepository;

    @MockitoBean
    private BookingUserRepository bookingUserRepository;

    @MockitoBean
    private BookingAvailabilityRepository bookingAvailabilityRepository;

    @Test
    void servesSinglePageFrontend() throws Exception {
        mockMvc.perform(get("/"))
                .andExpect(status().isOk());
    }

    @Test
    void reportsConcurrentClassroomEditAsConflict() throws Exception {
        doThrow(new ConcurrentUpdateException()).when(classroomRepository).update(any());

        mockMvc.perform(put("/api/classrooms/" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Room A\",\"seatingCapacity\":10,\"equipment\":[],\"accessible\":false}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value(
                        "This record changed while you were editing it. Reload the latest data and retry."));
    }

    @Test
    void listsCustomers() throws Exception {
        when(customerRepository.findAll()).thenReturn(List.of(
                new CompanyCustomer(UUID.randomUUID(), "Acme Ltd", "acme@example.test", 6),
                new IndividualCustomer(UUID.randomUUID(), "Alice", "alice@example.test", 7)));

        mockMvc.perform(get("/api/customers"))
                .andExpect(status().isOk())
                .andExpect(hasFields("/0", "id", "type", "name", "email", "customerNumber"))
                .andExpect(jsonPath("$[0].id").isString())
                .andExpect(jsonPath("$[0].name").value("Acme Ltd"))
                .andExpect(jsonPath("$[0].customerNumber").value(6))
                .andExpect(jsonPath("$[1].customerNumber").value(7))
                .andExpect(jsonPath("$[0].type").value("COMPANY"))
                .andExpect(jsonPath("$[1].type").value("INDIVIDUAL"));
    }

    @Test
    void registersCompanyCustomer() throws Exception {
        when(customerRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        mockMvc.perform(post("/api/customers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"COMPANY\",\"name\":\"Acme\",\"email\":\"a@example.test\"}"))
                .andExpect(status().isCreated())
                .andExpect(hasFields("", "id", "type", "name", "email", "customerNumber"))
                .andExpect(jsonPath("$.type").value("COMPANY"))
                .andExpect(jsonPath("$.name").value("Acme"));
    }

    @Test
    void registersIndividualCustomer() throws Exception {
        when(customerRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        mockMvc.perform(post("/api/customers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"INDIVIDUAL\",\"name\":\"Alice\",\"email\":\"alice@example.test\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.type").value("INDIVIDUAL"));
    }

    @Test
    void rejectsUnknownCustomerType() throws Exception {
        mockMvc.perform(post("/api/customers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"ROBOT\",\"name\":\"X\",\"email\":\"x@example.test\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(hasFields("", "error"))
                .andExpect(jsonPath("$.error").value("type must be COMPANY or INDIVIDUAL."));
    }

    @Test
    void rejectsBlankCustomerName() throws Exception {
        mockMvc.perform(post("/api/customers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"COMPANY\",\"name\":\"  \",\"email\":\"a@example.test\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Customer name must not be blank."));
    }

    @Test
    void listsClassroomsWithEquipment() throws Exception {
        when(classroomRepository.findAll()).thenReturn(List.of(sampleClassroom()));

        mockMvc.perform(get("/api/classrooms"))
                .andExpect(status().isOk())
                .andExpect(hasFields("/0", "id", "name", "seatingCapacity", "accessible", "equipment"))
                .andExpect(hasFields("/0/equipment/0", "id", "name"))
                .andExpect(jsonPath("$[0].accessible").isBoolean())
                .andExpect(jsonPath("$[0].name").value("Room A"))
                .andExpect(jsonPath("$[0].seatingCapacity").value(20))
                .andExpect(jsonPath("$[0].equipment.length()").value(2));
    }

    @Test
    void createsClassroom() throws Exception {
        when(equipmentRepository.findAll()).thenReturn(List.of(PROJECTOR, WHITEBOARD));
        when(classroomRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        mockMvc.perform(post("/api/classrooms")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Room B\",\"seatingCapacity\":15,"
                                + "\"equipment\":[\"PROJECTOR\"],\"accessible\":true}"))
                .andExpect(status().isCreated())
                .andExpect(hasFields("", "id", "name", "seatingCapacity", "accessible", "equipment"))
                .andExpect(jsonPath("$.name").value("Room B"));
    }

    @Test
    void rejectsClassroomWithUnknownEquipment() throws Exception {
        when(equipmentRepository.findAll()).thenReturn(List.of(PROJECTOR));

        mockMvc.perform(post("/api/classrooms")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Room C\",\"seatingCapacity\":10,"
                                + "\"equipment\":[\"Hologram\"],\"accessible\":false}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void updatesClassroom() throws Exception {
        Classroom sample = sampleClassroom();
        var current = new java.util.concurrent.atomic.AtomicReference<>(sample);
        when(equipmentRepository.findAll()).thenReturn(List.of(PROJECTOR, WHITEBOARD));
        org.mockito.Mockito.doAnswer(invocation -> {
            current.set(invocation.getArgument(0));
            return null;
        }).when(classroomRepository).update(any());
        when(classroomRepository.findAll())
                .thenAnswer(invocation -> List.of(current.get()));

        mockMvc.perform(put("/api/classrooms/" + sample.id())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Room A2\",\"seatingCapacity\":25,"
                                + "\"equipment\":[\"PROJECTOR\",\"WHITEBOARD\"],\"accessible\":true}"))
                .andExpect(status().isOk())
                .andExpect(hasFields("", "id", "name", "seatingCapacity", "accessible", "equipment"))
                .andExpect(jsonPath("$.name").value("Room A2"))
                .andExpect(jsonPath("$.seatingCapacity").value(25));
    }

    @Test
    void deletesClassroom() throws Exception {
        mockMvc.perform(delete("/api/classrooms/" + UUID.randomUUID()))
                .andExpect(status().isNoContent());
    }

    @Test
    void listsEquipmentCatalog() throws Exception {
        when(equipmentRepository.findAll()).thenReturn(List.of(PROJECTOR, WHITEBOARD));

        mockMvc.perform(get("/api/equipment"))
                .andExpect(status().isOk())
                .andExpect(hasFields("/0", "id", "name"))
                .andExpect(jsonPath("$[0].name").value("PROJECTOR"))
                .andExpect(jsonPath("$[1].name").value("WHITEBOARD"));
    }

    @Test
    void findsAvailableRooms() throws Exception {
        when(equipmentRepository.findAll()).thenReturn(List.of(PROJECTOR, WHITEBOARD));
        when(classroomRepository.findAll()).thenReturn(List.of(sampleClassroom()));
        when(bookingAvailabilityRepository.findOverlapping(any(), any())).thenReturn(List.of());

        mockMvc.perform(get("/api/rooms/search")
                        .param("minCapacity", "10")
                        .param("accessible", "true")
                        .param("equipment", "PROJECTOR")
                        .param("startsAt", START.toString())
                        .param("endsAt", END.toString()))
                .andExpect(status().isOk())
                .andExpect(hasFields("/0", "id", "name", "seatingCapacity", "accessible", "equipment"))
                .andExpect(jsonPath("$[0].equipment[0]").value("PROJECTOR"))
                .andExpect(jsonPath("$[0].name").value("Room A"));
    }

    @Test
    void searchRejectsUnknownEquipment() throws Exception {
        when(equipmentRepository.findAll()).thenReturn(List.of(PROJECTOR));

        mockMvc.perform(get("/api/rooms/search")
                        .param("minCapacity", "10")
                        .param("equipment", "Hologram")
                        .param("startsAt", START.toString())
                        .param("endsAt", END.toString()))
                .andExpect(status().isBadRequest());
    }

    @Test
    void searchRejectsInvertedTimeRange() throws Exception {
        when(equipmentRepository.findAll()).thenReturn(List.of(PROJECTOR));

        mockMvc.perform(get("/api/rooms/search")
                        .param("minCapacity", "10")
                        .param("startsAt", END.toString())
                        .param("endsAt", START.toString()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error")
                        .value("Search start time must be before end time."));
    }

    @Test
    void createsBooking() throws Exception {
        UUID customerId = UUID.randomUUID();
        UUID classroomId = UUID.randomUUID();
        stubBookingHappyPath(customerId, classroomId, List.of());

        mockMvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bookingJson(customerId, classroomId)))
                .andExpect(status().isCreated())
                .andExpect(hasFields("", "id", "customerId", "classroomId", "startsAt", "endsAt", "comments"))
                .andExpect(jsonPath("$.startsAt").value(START.toString()))
                .andExpect(jsonPath("$.endsAt").value(END.toString()))
                .andExpect(jsonPath("$.classroomId").value(classroomId.toString()))
                .andExpect(jsonPath("$.comments").value("web test"));
    }

    @Test
    void rejectsDuplicateBookingWithConflict() throws Exception {
        UUID customerId = UUID.randomUUID();
        UUID classroomId = UUID.randomUUID();
        stubBookingHappyPath(customerId, classroomId,
                List.of(new Booking(UUID.randomUUID(), customerId, UUID.randomUUID(), classroomId,
                        START, END, null)));

        mockMvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bookingJson(customerId, classroomId)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error")
                        .value("The selected classroom is already booked for that time."));
    }

    @Test
    void rejectsBookingForUnknownCustomer() throws Exception {
        UUID classroomId = UUID.randomUUID();
        when(customerRepository.findById(any())).thenReturn(Optional.empty());
        when(classroomRepository.findById(classroomId)).thenReturn(Optional.of(sampleClassroom()));
        when(equipmentRepository.findAll()).thenReturn(List.of(PROJECTOR, WHITEBOARD));

        mockMvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bookingJson(UUID.randomUUID(), classroomId)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Select a registered customer."));
    }

    @Test
    void rejectsBookingWhenRoomDoesNotMeetRequirements() throws Exception {
        UUID customerId = UUID.randomUUID();
        Classroom tiny = new Classroom(UUID.randomUUID(), "Tiny", 2, Set.of(WHITEBOARD), false);
        when(customerRepository.findById(customerId))
                .thenReturn(Optional.of(new IndividualCustomer(customerId, "Alice", "alice@example.test")));
        when(classroomRepository.findById(tiny.id())).thenReturn(Optional.of(tiny));
        when(equipmentRepository.findAll()).thenReturn(List.of(PROJECTOR, WHITEBOARD));

        mockMvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bookingJson(customerId, tiny.id())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error")
                        .value("The selected classroom does not meet the requirements."));
    }

    @Test
    void upcomingScheduleUsesTheInjectedStockholmClock() throws Exception {
        var start = OffsetDateTime.parse("2026-12-01T00:00Z");
        var booking = new Booking(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                UUID.randomUUID(), start, start.plusHours(1), "At frozen cutoff");
        when(bookingScheduleRepository.findAllUpcoming(any())).thenReturn(List.of(booking));

        mockMvc.perform(get("/api/bookings/upcoming"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(booking.id().toString()));
        org.mockito.Mockito.verify(bookingScheduleRepository).findAllUpcoming(
                OffsetDateTime.parse("2026-12-01T01:00+01:00"));
    }

    @Test
    void listsAllUpcomingBookings() throws Exception {
        when(bookingScheduleRepository.findAllUpcoming(any())).thenReturn(List.of(sampleBooking()));

        mockMvc.perform(get("/api/bookings/upcoming"))
                .andExpect(status().isOk())
                .andExpect(hasFields("/0", "id", "customerId", "bookingUserId", "classroomId", "startsAt", "endsAt", "comments"))
                .andExpect(jsonPath("$[0].comments").value("web test"));
    }

    @Test
    void listsUpcomingBookingsForOneClassroom() throws Exception {
        Booking booking = sampleBooking();
        when(bookingScheduleRepository.findUpcomingByClassroom(eq(booking.classroomId()), any()))
                .thenReturn(List.of(booking));

        mockMvc.perform(get("/api/bookings/upcoming")
                        .param("scope", "classroom")
                        .param("id", booking.classroomId().toString()))
                .andExpect(status().isOk())
                .andExpect(hasFields("/0", "id", "customerId", "bookingUserId", "classroomId", "startsAt", "endsAt", "comments"))
                .andExpect(jsonPath("$[0].classroomId")
                        .value(booking.classroomId().toString()));
    }

    @Test
    void listsUpcomingBookingsForOneCustomer() throws Exception {
        Booking booking = sampleBooking();
        when(bookingScheduleRepository.findUpcomingByCustomer(eq(booking.customerId()), any()))
                .thenReturn(List.of(booking));

        mockMvc.perform(get("/api/bookings/upcoming")
                        .param("scope", "customer")
                        .param("id", booking.customerId().toString()))
                .andExpect(status().isOk())
                .andExpect(hasFields("/0", "id", "customerId", "bookingUserId", "classroomId", "startsAt", "endsAt", "comments"))
                .andExpect(jsonPath("$[0].customerId")
                        .value(booking.customerId().toString()));
    }

    @Test
    void scopeClassroomRequiresId() throws Exception {
        mockMvc.perform(get("/api/bookings/upcoming").param("scope", "classroom"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error")
                        .value("classroom id is required for scope=classroom"));
    }

    @Test
    void rejectsUnknownScheduleScope() throws Exception {
        mockMvc.perform(get("/api/bookings/upcoming").param("scope", "everything"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error")
                        .value("scope must be one of: all, classroom, customer."));
    }

    @Test
    void rejectsNegativeMinCapacity() throws Exception {
        UUID customerId = UUID.randomUUID();
        UUID classroomId = UUID.randomUUID();

        mockMvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"customerId":"%s","classroomId":"%s",
                                 "bookingUserName":"Web Tester","bookingUserEmail":"web@example.test",
                                 "startsAt":"%s","endsAt":"%s",
                                 "minCapacity":-5,"accessible":false,
                                 "equipment":[],"comments":null}
                                """.formatted(customerId, classroomId, START, END)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("minCapacity must not be negative."));
    }

    @Test
    void rejectsBookingWithMissingCustomerId() throws Exception {
        UUID classroomId = UUID.randomUUID();

        mockMvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"customerId":null,"classroomId":"%s",
                                 "bookingUserName":"Web Tester","bookingUserEmail":"web@example.test",
                                 "startsAt":"%s","endsAt":"%s",
                                 "minCapacity":10,"accessible":false,
                                 "equipment":[],"comments":null}
                                """.formatted(classroomId, START, END)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("customerId is required."));
    }

    @Test
    void rejectsBookingWithMissingStartsAt() throws Exception {
        UUID customerId = UUID.randomUUID();
        UUID classroomId = UUID.randomUUID();

        mockMvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"customerId":"%s","classroomId":"%s",
                                 "bookingUserName":"Web Tester","bookingUserEmail":"web@example.test",
                                 "startsAt":null,"endsAt":"%s",
                                 "minCapacity":10,"accessible":false,
                                 "equipment":[],"comments":null}
                                """.formatted(customerId, classroomId, END)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("startsAt is required."));
    }

    @Test
    void searchRejectsMalformedTimestamp() throws Exception {
        when(equipmentRepository.findAll()).thenReturn(List.of(PROJECTOR));

        mockMvc.perform(get("/api/rooms/search")
                        .param("minCapacity", "10")
                        .param("startsAt", "not-a-timestamp")
                        .param("endsAt", END.toString()))
                .andExpect(status().isBadRequest());
    }

    @Test
    void rejectsClassroomWithNullEquipmentElement() throws Exception {
        when(equipmentRepository.findAll()).thenReturn(List.of(PROJECTOR));

        mockMvc.perform(post("/api/classrooms")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Room D\",\"seatingCapacity\":10,"
                                + "\"equipment\":[null],\"accessible\":false}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Equipment names must not be blank."));
    }

    @Test
    void rejectsDuplicateCustomerEmail() throws Exception {
        when(customerRepository.save(any())).thenThrow(
                new IllegalArgumentException("An account with that email already exists."));

        mockMvc.perform(post("/api/customers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"INDIVIDUAL\",\"name\":\"Dup\",\"email\":\"dualice@example.test\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error")
                        .value("An account with that email already exists."));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{}",
            "{\"type\":\"COMPANY\",\"name\":\"Alice\",\"email\":\"bad-email\"}",
            "{\"type\":null,\"name\":null,\"email\":null}"
    })
    void rejectsInvalidCustomerBeforePersistence(String body) throws Exception {
        mockMvc.perform(post("/api/customers").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").isNotEmpty());
        verifyNoInteractions(customerRepository);
    }

    @Test
    void acceptsLowercaseCustomerType() throws Exception {
        when(customerRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        mockMvc.perform(post("/api/customers").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"individual\",\"name\":\"Alice\",\"email\":\"alice@example.test\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Alice"));
    }

    @Test
    void reportsMultipleViolationsInStableOrder() throws Exception {
        mockMvc.perform(post("/api/classrooms").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value(
                        "Classroom name must not be blank. seatingCapacity must be positive."));
        verifyNoInteractions(classroomRepository, equipmentRepository);
    }

    @ParameterizedTest
    @ValueSource(strings = {"name", "seatingCapacity", "equipment"})
    void rejectsInvalidClassroomOnCreateAndUpdate(String field) throws Exception {
        var body = new ObjectMapper().createObjectNode()
                .put("name", "Room A").put("seatingCapacity", 10);
        switch (field) {
            case "name" -> body.putNull(field);
            case "seatingCapacity" -> body.put(field, -1);
            default -> body.putArray(field).add(" ");
        }
        for (var request : List.of(post("/api/classrooms"),
                put("/api/classrooms/" + UUID.randomUUID()))) {
            mockMvc.perform(request.contentType(MediaType.APPLICATION_JSON).content(body.toString()))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error").isNotEmpty());
        }
        verifyNoInteractions(classroomRepository, equipmentRepository);
    }

    static Stream<org.junit.jupiter.params.provider.Arguments> invalidBookingFields() {
        return Stream.of(
                org.junit.jupiter.params.provider.Arguments.of("classroomId", null),
                org.junit.jupiter.params.provider.Arguments.of("endsAt", null),
                org.junit.jupiter.params.provider.Arguments.of("bookingUserName", " "),
                org.junit.jupiter.params.provider.Arguments.of("bookingUserEmail", "invalid"),
                org.junit.jupiter.params.provider.Arguments.of("bookingUserEmail", null),
                org.junit.jupiter.params.provider.Arguments.of("customerId", "invalid-uuid"),
                org.junit.jupiter.params.provider.Arguments.of("startsAt", "invalid-time"));
    }

    @ParameterizedTest
    @MethodSource("invalidBookingFields")
    void rejectsInvalidBookingBeforeRepositoryAccess(String field, String value) throws Exception {
        var body = new ObjectMapper().readTree(bookingJson(UUID.randomUUID(), UUID.randomUUID()));
        ((com.fasterxml.jackson.databind.node.ObjectNode) body).put(field, value);
        mockMvc.perform(post("/api/bookings").contentType(MediaType.APPLICATION_JSON).content(body.toString()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").isNotEmpty());
        verifyNoInteractions(customerRepository, classroomRepository, equipmentRepository,
                bookingRepository, bookingUserRepository);
    }

    @Test
    void rejectsNullBookingEquipmentElement() throws Exception {
        var body = (com.fasterxml.jackson.databind.node.ObjectNode) new ObjectMapper()
                .readTree(bookingJson(UUID.randomUUID(), UUID.randomUUID()));
        body.putArray("equipment").addNull();
        mockMvc.perform(post("/api/bookings").contentType(MediaType.APPLICATION_JSON).content(body.toString()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Equipment names must not be blank."));
        verifyNoInteractions(customerRepository, classroomRepository, equipmentRepository,
                bookingRepository, bookingUserRepository);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "{", "null", "[]"})
    void returnsJsonForUnreadableBodies(String body) throws Exception {
        mockMvc.perform(post("/api/customers").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value(
                        "Request body must be valid JSON with correctly typed fields."));
        verifyNoInteractions(customerRepository);
    }

    @Test
    void returnsJsonForMissingSearchParameter() throws Exception {
        mockMvc.perform(get("/api/rooms/search"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("minCapacity is required."));
    }

    @Test
    void returnsJsonForInvalidParameterTypes() throws Exception {
        mockMvc.perform(delete("/api/classrooms/not-a-uuid"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("id has an invalid value."));
        mockMvc.perform(get("/api/bookings/upcoming").param("id", "invalid"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("id has an invalid value."));
        mockMvc.perform(get("/api/rooms/search").param("minCapacity", "many")
                        .param("startsAt", START.toString()).param("endsAt", END.toString()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("minCapacity has an invalid value."));
        verifyNoInteractions(classroomRepository, bookingRepository);
    }

    @ParameterizedTest
    @ValueSource(strings = {"omitted", "zero", "null"})
    void acceptsOptionalBookingDefaults(String capacity) throws Exception {
        UUID customerId = UUID.randomUUID();
        UUID classroomId = UUID.randomUUID();
        stubBookingHappyPath(customerId, classroomId, List.of());
        var body = (com.fasterxml.jackson.databind.node.ObjectNode) new ObjectMapper()
                .readTree(bookingJson(customerId, classroomId));
        body.remove(List.of("minCapacity", "equipment", "comments", "accessible"));
        if (capacity.equals("zero")) body.put("minCapacity", 0);
        if (capacity.equals("null")) body.putNull("minCapacity");
        mockMvc.perform(post("/api/bookings").contentType(MediaType.APPLICATION_JSON).content(body.toString()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.comments").value(""));
    }

    @Test
    void hidesPersistenceDetailsFromClients() throws Exception {
        when(customerRepository.findAll()).thenThrow(new PersistenceException(
                "private database connection details", new IllegalStateException("SQL details")));
        mockMvc.perform(get("/api/customers"))
                .andExpect(status().isInternalServerError())
                .andExpect(hasFields("", "error"))
                .andExpect(jsonPath("$.error").value(
                        "Unable to complete the request. Please try again later."));
    }

    @Test
    void rejectsBookingWithInvertedTimeRangeBeforeSaving() throws Exception {
        var body = (com.fasterxml.jackson.databind.node.ObjectNode) new ObjectMapper()
                .readTree(bookingJson(UUID.randomUUID(), UUID.randomUUID()));
        body.put("startsAt", END.toString()).put("endsAt", START.toString());
        when(equipmentRepository.findAll()).thenReturn(List.of(PROJECTOR));
        mockMvc.perform(post("/api/bookings").contentType(MediaType.APPLICATION_JSON).content(body.toString()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Booking start must be before its end."));
        verifyNoInteractions(customerRepository, classroomRepository, bookingRepository, bookingUserRepository);
    }

    @Test
    void searchRejectsInvalidBooleanAndNonPositiveCapacity() throws Exception {
        mockMvc.perform(get("/api/rooms/search").param("minCapacity", "1")
                        .param("accessible", "invalid")
                        .param("startsAt", START.toString()).param("endsAt", END.toString()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("accessible has an invalid value."));
        mockMvc.perform(get("/api/rooms/search").param("minCapacity", "0")
                        .param("startsAt", START.toString()).param("endsAt", END.toString()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").isNotEmpty());
        verifyNoInteractions(classroomRepository, bookingAvailabilityRepository);
    }

    @Test
    void missingClassroomUpdateReturnsNotFound() throws Exception {
        doThrow(new ClassroomNotFoundException()).when(classroomRepository).update(any());
        mockMvc.perform(put("/api/classrooms/" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Room A\",\"seatingCapacity\":10}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("Classroom not found."));
    }

    @Test
    void missingClassroomDeletionReturnsNotFound() throws Exception {
        doThrow(new ClassroomNotFoundException()).when(classroomRepository).deleteById(any());
        mockMvc.perform(delete("/api/classrooms/" + UUID.randomUUID()))
                .andExpect(status().isNotFound())
                .andExpect(hasFields("", "error"))
                .andExpect(jsonPath("$.error").value("Classroom not found."));
    }

    @Test
    void bookedClassroomDeletionReturnsConflict() throws Exception {
        doThrow(new ClassroomInUseException()).when(classroomRepository).deleteById(any());
        mockMvc.perform(delete("/api/classrooms/" + UUID.randomUUID()))
                .andExpect(status().isConflict())
                .andExpect(hasFields("", "error"))
                .andExpect(jsonPath("$.error").value("A classroom with bookings cannot be deleted."));
    }

    @Test
    void servesExtractedFrontendAssets() throws Exception {
        mockMvc.perform(get("/app.js")).andExpect(status().isOk());
        mockMvc.perform(get("/styles.css")).andExpect(status().isOk());
    }

    private static ResultMatcher hasFields(String pointer, String... expected) {
        return result -> {
            var object = new ObjectMapper().readTree(result.getResponse().getContentAsString()).at(pointer);
            Set<String> fields = new java.util.HashSet<>();
            object.fieldNames().forEachRemaining(fields::add);
            assertEquals(Set.of(expected), fields, "JSON contract at " + pointer);
        };
    }

    private void stubBookingHappyPath(UUID customerId, UUID classroomId,
                                      List<Booking> overlapping) {
        when(customerRepository.findById(customerId))
                .thenReturn(Optional.of(new IndividualCustomer(customerId, "Alice", "alice@example.test")));
        when(classroomRepository.findById(classroomId))
                .thenReturn(Optional.of(classroomWithId(classroomId)));
        when(equipmentRepository.findAll()).thenReturn(List.of(PROJECTOR, WHITEBOARD));
        when(bookingRepository.findOverlapping(eq(classroomId), any(), any()))
                .thenReturn(overlapping);
        when(bookingUserRepository.findByEmail(anyString())).thenReturn(Optional.empty());
        when(bookingRepository.save(any(), any()))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }

    private Classroom classroomWithId(UUID id) {
        return new Classroom(id, "Room A", 20, Set.of(PROJECTOR, WHITEBOARD), true);
    }

    private Classroom sampleClassroom() {
        return classroomWithId(UUID.fromString("10000000-0000-0000-0000-000000000007"));
    }

    private Booking sampleBooking() {
        return new Booking(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                UUID.fromString("10000000-0000-0000-0000-000000000007"),
                START, END, "web test");
    }

    private String bookingJson(UUID customerId, UUID classroomId) {
        return """
                {"customerId":"%s","classroomId":"%s",
                 "bookingUserName":"Web Tester","bookingUserEmail":"web@example.test",
                 "startsAt":"%s","endsAt":"%s",
                 "minCapacity":10,"accessible":true,
                 "equipment":["PROJECTOR"],"comments":"web test"}
                """.formatted(customerId, classroomId, START, END);
    }
}
