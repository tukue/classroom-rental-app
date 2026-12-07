package com.classroombooking.web;

import com.classroombooking.domain.model.Booking;
import com.classroombooking.domain.model.Classroom;
import com.classroombooking.domain.model.CompanyCustomer;
import com.classroombooking.domain.model.Equipment;
import com.classroombooking.domain.model.IndividualCustomer;
import com.classroombooking.infrastructure.database.ConnectionFactory;
import com.classroombooking.infrastructure.database.DatabaseInitializer;
import com.classroombooking.infrastructure.persistence.JdbcBookingAvailabilityRepository;
import com.classroombooking.infrastructure.persistence.JdbcBookingRepository;
import com.classroombooking.infrastructure.persistence.JdbcBookingUserRepository;
import com.classroombooking.infrastructure.persistence.JdbcClassroomRepository;
import com.classroombooking.infrastructure.persistence.JdbcCustomerRepository;
import com.classroombooking.infrastructure.persistence.JdbcEquipmentRepository;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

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

/** Web-layer tests with mocked JDBC repositories; no database required. */
@SpringBootTest
@AutoConfigureMockMvc
class WebApiTest {

    private static final Equipment PROJECTOR = new Equipment(
            UUID.fromString("00000000-0000-0000-0000-000000000001"), "PROJECTOR");
    private static final Equipment WHITEBOARD = new Equipment(
            UUID.fromString("00000000-0000-0000-0000-000000000002"), "WHITEBOARD");
    private static final OffsetDateTime START = OffsetDateTime.parse("2027-03-10T09:00:00Z");
    private static final OffsetDateTime END = OffsetDateTime.parse("2027-03-10T11:00:00Z");

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ConnectionFactory connectionFactory;

    @MockitoBean
    private DatabaseInitializer databaseInitializer;

    @MockitoBean
    private JdbcCustomerRepository customerRepository;

    @MockitoBean
    private JdbcClassroomRepository classroomRepository;

    @MockitoBean
    private JdbcEquipmentRepository equipmentRepository;

    @MockitoBean
    private JdbcBookingRepository bookingRepository;

    @MockitoBean
    private JdbcBookingUserRepository bookingUserRepository;

    @MockitoBean
    private JdbcBookingAvailabilityRepository bookingAvailabilityRepository;

    @Test
    void servesSinglePageFrontend() throws Exception {
        mockMvc.perform(get("/"))
                .andExpect(status().isOk());
    }

    @Test
    void listsCustomers() throws Exception {
        when(customerRepository.findAll()).thenReturn(List.of(
                new CompanyCustomer(UUID.randomUUID(), "Acme Ltd", "acme@example.test"),
                new IndividualCustomer(UUID.randomUUID(), "Pat", "pat@example.test")));

        mockMvc.perform(get("/api/customers"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("Acme Ltd"))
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
                .andExpect(jsonPath("$.type").value("COMPANY"))
                .andExpect(jsonPath("$.name").value("Acme"));
    }

    @Test
    void registersIndividualCustomer() throws Exception {
        when(customerRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        mockMvc.perform(post("/api/customers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"INDIVIDUAL\",\"name\":\"Pat\",\"email\":\"p@example.test\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.type").value("INDIVIDUAL"));
    }

    @Test
    void rejectsUnknownCustomerType() throws Exception {
        mockMvc.perform(post("/api/customers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"ROBOT\",\"name\":\"X\",\"email\":\"x@example.test\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("type must be COMPANY or INDIVIDUAL."));
    }

    @Test
    void rejectsBlankCustomerName() throws Exception {
        mockMvc.perform(post("/api/customers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"COMPANY\",\"name\":\"  \",\"email\":\"a@example.test\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Company name must not be blank."));
    }

    @Test
    void listsClassroomsWithEquipment() throws Exception {
        when(classroomRepository.findAll()).thenReturn(List.of(sampleClassroom()));

        mockMvc.perform(get("/api/classrooms"))
                .andExpect(status().isOk())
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
                .thenReturn(Optional.of(new IndividualCustomer(customerId, "Pat", "p@example.test")));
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
    void listsAllUpcomingBookings() throws Exception {
        when(bookingRepository.findAllUpcoming(any())).thenReturn(List.of(sampleBooking()));

        mockMvc.perform(get("/api/bookings/upcoming"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].comments").value("web test"));
    }

    @Test
    void listsUpcomingBookingsForOneClassroom() throws Exception {
        Booking booking = sampleBooking();
        when(bookingRepository.findUpcomingByClassroom(eq(booking.classroomId()), any()))
                .thenReturn(List.of(booking));

        mockMvc.perform(get("/api/bookings/upcoming")
                        .param("scope", "classroom")
                        .param("id", booking.classroomId().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].classroomId")
                        .value(booking.classroomId().toString()));
    }

    @Test
    void listsUpcomingBookingsForOneCustomer() throws Exception {
        Booking booking = sampleBooking();
        when(bookingRepository.findUpcomingByCustomer(eq(booking.customerId()), any()))
                .thenReturn(List.of(booking));

        mockMvc.perform(get("/api/bookings/upcoming")
                        .param("scope", "customer")
                        .param("id", booking.customerId().toString()))
                .andExpect(status().isOk())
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

    private void stubBookingHappyPath(UUID customerId, UUID classroomId,
                                      List<Booking> overlapping) {
        when(customerRepository.findById(customerId))
                .thenReturn(Optional.of(new IndividualCustomer(customerId, "Pat", "p@example.test")));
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
