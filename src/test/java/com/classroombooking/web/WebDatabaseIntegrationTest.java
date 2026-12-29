package com.classroombooking.web;

import org.springframework.test.context.bean.override.mockito.MockitoBean;

import org.junit.jupiter.api.BeforeEach;
import java.time.Instant;
import java.time.Clock;
import java.time.OffsetDateTime;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import com.classroombooking.web.security.AccountStore;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.client.RestTemplate;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import com.classroombooking.domain.model.Booking;
import com.classroombooking.domain.model.BookingUser;
import com.classroombooking.domain.model.Classroom;
import com.classroombooking.domain.model.CompanyCustomer;
import com.classroombooking.domain.model.IndividualCustomer;
import com.classroombooking.domain.repository.BookingAvailabilityRepository;
import com.classroombooking.domain.repository.BookingRepository;
import com.classroombooking.domain.repository.BookingScheduleRepository;
import com.classroombooking.domain.repository.BookingUserRepository;
import com.classroombooking.domain.repository.ClassroomRepository;
import com.classroombooking.domain.repository.CustomerRepository;
import com.classroombooking.domain.repository.EquipmentRepository;

import static org.mockito.Mockito.when;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Real HTTP and Hibernate-to-PostgreSQL integration tests; run only against an isolated database. */
@EnabledIfSystemProperty(named = "db.integration", matches = "true")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"app.database.seed-demo=false", "server.servlet.session.cookie.secure=false"})
class WebDatabaseIntegrationTest {
    @MockitoBean
    private Clock bookingClock;

    @BeforeEach
    void freezeBookingClock() {
        when(bookingClock.getZone()).thenReturn(java.time.ZoneId.of("Europe/Stockholm"));
        when(bookingClock.instant())
                .thenReturn(Instant.parse("2026-12-01T00:00:00Z"));
    }

    private static final ParameterizedTypeReference<Map<String, Object>> MAP =
            new ParameterizedTypeReference<>() { };
    private static final ParameterizedTypeReference<List<Map<String, Object>>> LIST_OF_MAPS =
            new ParameterizedTypeReference<>() { };

    @LocalServerPort
    private int port;

    private RestTemplate http;
    @Autowired private AccountStore accounts;
    @Autowired private CustomerRepository customerRepository;
    @Autowired private ClassroomRepository classroomRepository;
    @Autowired private EquipmentRepository equipmentRepository;
    @Autowired private BookingRepository bookingRepository;
    @Autowired private BookingScheduleRepository bookingScheduleRepository;
    @Autowired private BookingAvailabilityRepository bookingAvailabilityRepository;
    @Autowired private BookingUserRepository bookingUserRepository;
    private String loginEmail;
    private String staffEmail;
    private static final String LOGIN_PASSWORD = "isolated-test-password";

    @BeforeEach
    void login() {
        loginEmail = "http-test-" + UUID.randomUUID() + "@example.test";
        accounts.create(loginEmail, LOGIN_PASSWORD, "ADMIN");
        http = SessionTestClient.login(url(""), loginEmail, LOGIN_PASSWORD);
    }

    @AfterEach
    void removeAccount() {
        if (loginEmail != null) jdbc.update("DELETE FROM staff_accounts WHERE username = ?", loginEmail);
        if (staffEmail != null) jdbc.update("DELETE FROM staff_accounts WHERE username = ?", staffEmail);
    }

    @Autowired
    private JdbcTemplate jdbc;

    private String testSuffix;

    @AfterEach
    void removeTestFixtures() {
        if (testSuffix == null) {
            return;
        }
        jdbc.update("""
                DELETE FROM bookings
                WHERE customer_id IN (SELECT customer_id FROM customers WHERE email IN (?, ?))
                   OR classroom_id IN (SELECT classroom_id FROM classrooms WHERE name IN (?, ?))
                """, learnerEmail(testSuffix), concurrentEmail(testSuffix),
                tutoringRoomName(testSuffix), concurrentRoomName(testSuffix));
        jdbc.update("DELETE FROM booking_users WHERE email IN (?, ?, ?, ?, ?)",
                "contact-" + testSuffix + "@example.test",
                "first-" + testSuffix + "@example.test",
                "second-" + testSuffix + "@example.test",
                "adjacent-first-" + testSuffix + "@example.test",
                "adjacent-second-" + testSuffix + "@example.test");
        jdbc.update("DELETE FROM customers WHERE email IN (?, ?)",
                learnerEmail(testSuffix), concurrentEmail(testSuffix));
        jdbc.update("DELETE FROM classrooms WHERE name IN (?, ?)",
                tutoringRoomName(testSuffix), concurrentRoomName(testSuffix));
    }

    @Test
    void registrationSearchBookingScheduleAndRestartUseRealPostgres() {
        testSuffix = UUID.randomUUID().toString();
        String suffix = testSuffix;
        String email = learnerEmail(suffix);
        Map<String, Object> customer = createCustomer(email);
        assertTrue(((Number) customer.get("customerNumber")).longValue() > 0);
        Map<String, Object> room = createClassroom(tutoringRoomName(suffix), 2);
        String customerId = customer.get("id").toString();
        String roomId = room.get("id").toString();

        ResponseEntity<List<Map<String, Object>>> search = http.exchange(
                url("/api/rooms/search?minCapacity=1&startsAt=2027-01-04T10:00:00Z&endsAt=2027-01-04T11:00:00Z"),
                HttpMethod.GET, HttpEntity.EMPTY, LIST_OF_MAPS);
        assertEquals(200, search.getStatusCode().value());
        assertTrue(search.getBody().stream().anyMatch(found -> roomId.equals(found.get("id").toString())));

        Map<String, Object> booking = booking(customerId, roomId,
                "2027-01-04T10:00:00Z", "2027-01-04T11:00:00Z", "contact-" + suffix + "@example.test");
        ResponseEntity<Map<String, Object>> created = postMap("/api/bookings", booking);
        assertEquals(201, created.getStatusCode().value());

        ResponseEntity<List<Map<String, Object>>> schedule = http.exchange(
                url("/api/bookings/upcoming?scope=classroom&id=" + roomId),
                HttpMethod.GET, HttpEntity.EMPTY, LIST_OF_MAPS);
        assertEquals(1, schedule.getBody().size());
        assertEquals(roomId, schedule.getBody().getFirst().get("classroomId").toString());

        ResponseEntity<Map<String, Object>> duplicateCustomer = postMap("/api/customers",
                Map.of("type", "INDIVIDUAL", "name", "Duplicate Learner", "email", email));
        assertEquals(400, duplicateCustomer.getStatusCode().value());

        Map<String, Object> updatedRoom = Map.of("name", room.get("name"), "seatingCapacity", 3,
                "equipment", List.of(), "accessible", true);
        ResponseEntity<Map<String, Object>> updated = http.exchange(url("/api/classrooms/" + roomId),
                HttpMethod.PUT, new HttpEntity<>(updatedRoom), MAP);
        assertEquals(200, updated.getStatusCode().value());
        assertEquals(3, ((Number) updated.getBody().get("seatingCapacity")).intValue());

        ResponseEntity<Map<String, Object>> bookedRoomDelete = http.exchange(url("/api/classrooms/" + roomId),
                HttpMethod.DELETE, HttpEntity.EMPTY, MAP);
        assertEquals(409, bookedRoomDelete.getStatusCode().value());

        // Start a fresh Spring Boot context against the same isolated database to check restart persistence.
        try (ConfigurableApplicationContext restarted = new SpringApplicationBuilder(
                ClassroomBookingWebApplication.class)
                .run("--server.port=0", "--spring.config.import=", "--app.database.seed-demo=false", "--server.servlet.session.cookie.secure=false")) {
            String localServerPort = restarted.getEnvironment().getProperty("local.server.port");
            assertNotNull(localServerPort, "Restarted application must publish its bound HTTP port");
            int restartedPort = Integer.parseInt(localServerPort);
            RestTemplate restartedHttp = SessionTestClient.login(
                    "http://127.0.0.1:" + restartedPort, loginEmail, LOGIN_PASSWORD);
            ResponseEntity<List<Map<String, Object>>> persisted = restartedHttp.exchange(
                    "http://127.0.0.1:" + restartedPort + "/api/customers",
                    HttpMethod.GET, HttpEntity.EMPTY, LIST_OF_MAPS);
            assertTrue(persisted.getBody().stream()
                    .anyMatch(found -> email.equals(found.get("email"))));
            ResponseEntity<List<Map<String, Object>>> persistedSchedule = restartedHttp.exchange(
                    "http://127.0.0.1:" + restartedPort + "/api/bookings/upcoming?scope=all",
                    HttpMethod.GET, HttpEntity.EMPTY, LIST_OF_MAPS);
            assertTrue(persistedSchedule.getBody().stream()
                    .anyMatch(found -> roomId.equals(found.get("classroomId").toString())));
        }
    }

    @Test
    void hibernateRepositoriesPreserveDomainOperationsAgainstPostgres() {
        testSuffix = UUID.randomUUID().toString();
        String customerEmail = concurrentEmail(testSuffix);
        String roomName = concurrentRoomName(testSuffix);
        String contactEmail = "first-" + testSuffix + "@example.test";

        var customer = customerRepository.save(new IndividualCustomer(
                UUID.randomUUID(), "ORM Customer", customerEmail));
        assertTrue(customer.customerNumber() > 0);
        assertEquals(customer, customerRepository.findById(customer.id()).orElseThrow());
        assertTrue(customerRepository.findAll().stream().anyMatch(found -> found.id().equals(customer.id())));
        customerRepository.update(new CompanyCustomer(customer.id(), "ORM Company", customerEmail,
                customer.customerNumber()));
        assertEquals("ORM Company", customerRepository.findById(customer.id()).orElseThrow().name());

        var room = classroomRepository.save(new Classroom(UUID.randomUUID(), roomName, 8, Set.of(), true));
        assertEquals(room, classroomRepository.findById(room.id()).orElseThrow());
        assertTrue(classroomRepository.findAll().stream().anyMatch(found -> found.id().equals(room.id())));
        classroomRepository.update(new Classroom(room.id(), roomName, 12, Set.of(), false));
        assertEquals(12, classroomRepository.findById(room.id()).orElseThrow().seatingCapacity());
        assertNotNull(equipmentRepository.findAll());

        var contact = bookingUserRepository.save(new BookingUser(UUID.randomUUID(), "ORM Contact", contactEmail));
        assertEquals(contact, bookingUserRepository.findById(contact.id()).orElseThrow());
        assertEquals(contact, bookingUserRepository.findByEmail(contactEmail).orElseThrow());

        OffsetDateTime startsAt = OffsetDateTime.now(java.time.ZoneOffset.UTC).plusDays(2).withSecond(0).withNano(0);
        Booking booking = new Booking(UUID.randomUUID(), customer.id(), contact.id(), room.id(),
                startsAt, startsAt.plusHours(1), "ORM booking");
        Booking saved = bookingRepository.save(booking, contact);
        assertEquals(saved, bookingRepository.findById(saved.id()).orElseThrow());
        assertEquals(List.of(saved), bookingRepository.findOverlapping(room.id(), startsAt, startsAt.plusHours(1)));
        assertTrue(bookingAvailabilityRepository.findOverlapping(startsAt, startsAt.plusHours(1)).contains(saved));
        assertTrue(bookingScheduleRepository.findAllUpcoming(startsAt).contains(saved));
        assertTrue(bookingScheduleRepository.findUpcomingByClassroom(room.id(), startsAt).contains(saved));
        assertTrue(bookingScheduleRepository.findUpcomingByCustomer(customer.id(), startsAt).contains(saved));

        jdbc.update("DELETE FROM bookings WHERE booking_id = ?", saved.id());
        jdbc.update("DELETE FROM booking_users WHERE booking_user_id = ?", contact.id());
        classroomRepository.deleteById(room.id());
        customerRepository.deleteById(customer.id());
    }

    @Test
    void adminCanManageAccountsAndCredentialChangesRevokeExistingSessions() {
        staffEmail = "managed-staff-" + UUID.randomUUID() + "@example.test";
        String initialPassword = "initial account password";
        String changedPassword = "replacement account password";
        var created = http.exchange(url("/api/admin/accounts"), HttpMethod.POST,
                new HttpEntity<>(Map.of("username", staffEmail, "password", initialPassword, "role", "STAFF")), MAP);
        assertEquals(201, created.getStatusCode().value());
        assertEquals("STAFF", created.getBody().get("role"));
        assertEquals(true, created.getBody().get("enabled"));
        assertTrue(!created.getBody().containsKey("password") && !created.getBody().containsKey("passwordHash"));
        var duplicate = http.exchange(url("/api/admin/accounts"), HttpMethod.POST,
                new HttpEntity<>(Map.of("username", staffEmail, "password", initialPassword, "role", "STAFF")), MAP);
        assertEquals(409, duplicate.getStatusCode().value());
        var missingReset = http.exchange(url("/api/admin/accounts/missing@example.test/password"), HttpMethod.PUT,
                new HttpEntity<>(Map.of("password", changedPassword)), String.class);
        assertEquals(404, missingReset.getStatusCode().value());

        RestTemplate staff = SessionTestClient.login(url(""), staffEmail, initialPassword);
        String accountPath = "/api/admin/accounts/" + staffEmail;
        var reset = http.exchange(url(accountPath + "/password"), HttpMethod.PUT,
                new HttpEntity<>(Map.of("password", changedPassword)), String.class);
        assertEquals(204, reset.getStatusCode().value());
        assertEquals(401, staff.getForEntity(url("/api/auth/me"), String.class).getStatusCode().value());

        RestTemplate reauthenticated = SessionTestClient.login(url(""), staffEmail, changedPassword);
        assertEquals(200, reauthenticated.getForEntity(url("/api/auth/me"), String.class).getStatusCode().value());
        var disabled = http.exchange(url(accountPath + "/enabled"), HttpMethod.PATCH,
                new HttpEntity<>(Map.of("enabled", false)), MAP);
        assertEquals(200, disabled.getStatusCode().value());
        assertEquals(false, disabled.getBody().get("enabled"));
        assertEquals(401, reauthenticated.getForEntity(url("/api/auth/me"), String.class).getStatusCode().value());

        var deniedLogin = new RestTemplate(new org.springframework.http.client.JdkClientHttpRequestFactory(
                java.net.http.HttpClient.newBuilder()
                        .cookieHandler(new java.net.CookieManager(null, java.net.CookiePolicy.ACCEPT_ALL))
                        .followRedirects(java.net.http.HttpClient.Redirect.NEVER).build()));
        deniedLogin.setErrorHandler(new org.springframework.web.client.DefaultResponseErrorHandler() {
            @Override
            public boolean hasError(org.springframework.http.client.ClientHttpResponse response) { return false; }
        });
        Map<?, ?> csrf = deniedLogin.getForObject(url("/api/auth/csrf"), Map.class);
        var form = new org.springframework.util.LinkedMultiValueMap<String, String>();
        form.add("username", staffEmail);
        form.add("password", changedPassword);
        form.add(csrf.get("parameterName").toString(), csrf.get("token").toString());
        var response = deniedLogin.postForEntity(url("/login"), form, String.class);
        assertEquals(302, response.getStatusCode().value());
        assertEquals("/login?error", response.getHeaders().getLocation().getPath()
                + "?" + response.getHeaders().getLocation().getQuery());

        var enabled = http.exchange(url(accountPath + "/enabled"), HttpMethod.PATCH,
                new HttpEntity<>(Map.of("enabled", true)), MAP);
        assertEquals(200, enabled.getStatusCode().value());
        assertEquals(true, enabled.getBody().get("enabled"));
        RestTemplate reenabledStaff = SessionTestClient.login(url(""), staffEmail, changedPassword);
        assertEquals(200, reenabledStaff.getForEntity(url("/api/auth/me"), String.class).getStatusCode().value());
        var selfDisable = http.exchange(url("/api/admin/accounts/" + loginEmail + "/enabled"), HttpMethod.PATCH,
                new HttpEntity<>(Map.of("enabled", false)), MAP);
        assertEquals(400, selfDisable.getStatusCode().value());
        assertEquals(200, http.getForEntity(url("/api/auth/me"), String.class).getStatusCode().value());
    }

    @Test
    void concurrentOverlappingHttpBookingsProduceOneConflictWithoutOrphanBookingUsers() throws Exception {
        testSuffix = UUID.randomUUID().toString();
        String suffix = testSuffix;
        Map<String, Object> customer = createCustomer(concurrentEmail(suffix));
        Map<String, Object> room = createClassroom(concurrentRoomName(suffix), 3);
        String customerId = customer.get("id").toString();
        String roomId = room.get("id").toString();
        String firstEmail = "first-" + suffix + "@example.test";
        String secondEmail = "second-" + suffix + "@example.test";

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            Future<ResponseEntity<Map<String, Object>>> first = executor.submit(() -> concurrentPost(ready, start,
                    booking(customerId, roomId, "2027-01-04T09:00:00Z", "2027-01-04T10:00:00Z", firstEmail)));
            Future<ResponseEntity<Map<String, Object>>> second = executor.submit(() -> concurrentPost(ready, start,
                    booking(customerId, roomId, "2027-01-04T09:00:00Z", "2027-01-04T10:00:00Z", secondEmail)));
            assertTrue(ready.await(5, TimeUnit.SECONDS), "both HTTP requests should reach the start barrier");
            start.countDown();
            List<Integer> statuses = List.of(first.get(15, TimeUnit.SECONDS).getStatusCode().value(),
                    second.get(15, TimeUnit.SECONDS).getStatusCode().value()).stream().sorted().toList();
            assertEquals(List.of(201, 409), statuses);
        }

        assertEquals(1, countBookings(roomId, "2027-01-04T09:00:00Z", "2027-01-04T10:00:00Z"));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM booking_users WHERE email IN (?, ?)",
                Integer.class, firstEmail, secondEmail));

        ResponseEntity<Map<String, Object>> adjacentFirst = postMap("/api/bookings",
                booking(customerId, roomId, "2027-01-04T10:00:00Z", "2027-01-04T11:00:00Z",
                        "adjacent-first-" + suffix + "@example.test"));
        ResponseEntity<Map<String, Object>> adjacentSecond = postMap("/api/bookings",
                booking(customerId, roomId, "2027-01-04T11:00:00Z", "2027-01-04T12:00:00Z",
                        "adjacent-second-" + suffix + "@example.test"));
        assertEquals(201, adjacentFirst.getStatusCode().value());
        assertEquals(201, adjacentSecond.getStatusCode().value());
        assertEquals(3, countBookings(roomId, "2027-01-04T09:00:00Z", "2027-01-04T12:00:00Z"));
    }

    @Test
    void concurrentBookingsInDifferentRoomsReuseOneBookingUserForTheSameEmail() throws Exception {
        testSuffix = UUID.randomUUID().toString();
        Map<String, Object> customer = createCustomer(concurrentEmail(testSuffix));
        Map<String, Object> firstRoom = createClassroom(concurrentRoomName(testSuffix), 3);
        Map<String, Object> secondRoom = createClassroom(tutoringRoomName(testSuffix), 3);
        String customerId = customer.get("id").toString();
        String contactEmail = "contact-" + testSuffix + "@example.test";

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            Future<ResponseEntity<Map<String, Object>>> first = executor.submit(() -> concurrentPost(ready, start,
                    booking(customerId, firstRoom.get("id").toString(),
                            "2027-01-04T09:00:00Z", "2027-01-04T10:00:00Z", contactEmail)));
            Future<ResponseEntity<Map<String, Object>>> second = executor.submit(() -> concurrentPost(ready, start,
                    booking(customerId, secondRoom.get("id").toString(),
                            "2027-01-04T09:00:00Z", "2027-01-04T10:00:00Z", contactEmail)));
            assertTrue(ready.await(5, TimeUnit.SECONDS), "both HTTP requests should reach the start barrier");
            start.countDown();
            assertEquals(201, first.get(15, TimeUnit.SECONDS).getStatusCode().value());
            assertEquals(201, second.get(15, TimeUnit.SECONDS).getStatusCode().value());
        }

        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM booking_users WHERE email = ?",
                Integer.class, contactEmail));
        UUID persistedContactId = bookingUserRepository.findByEmail(contactEmail).orElseThrow().id();
        BookingUser repeatedSave = bookingUserRepository.save(
                new BookingUser(UUID.randomUUID(), "Another Contact Name", contactEmail));
        assertEquals(persistedContactId, repeatedSave.id());
        assertEquals(2, jdbc.queryForObject("SELECT count(*) FROM bookings WHERE classroom_id IN (?, ?)",
                Integer.class, UUID.fromString(firstRoom.get("id").toString()),
                UUID.fromString(secondRoom.get("id").toString())));
    }

    @Test
    void staffCanRegisterAndBookButDeniedClassroomWritesLeaveDatabaseUnchanged() {
        testSuffix = UUID.randomUUID().toString();
        staffEmail = "staff-" + testSuffix + "@example.test";
        accounts.create(staffEmail, LOGIN_PASSWORD, "STAFF");
        RestTemplate staff = SessionTestClient.login(url(""), staffEmail, LOGIN_PASSWORD);
        Map<String, Object> room = createClassroom(tutoringRoomName(testSuffix), 3);
        String roomId = room.get("id").toString();
        var registered = staff.exchange(url("/api/customers"), HttpMethod.POST,
                new HttpEntity<>(Map.of("type", "INDIVIDUAL", "name", "Staff Customer",
                        "email", learnerEmail(testSuffix))), MAP);
        assertEquals(201, registered.getStatusCode().value());
        String customerId = registered.getBody().get("id").toString();
        var created = staff.exchange(url("/api/bookings"), HttpMethod.POST,
                new HttpEntity<>(booking(customerId, roomId, "2027-01-04T13:00:00Z",
                        "2027-01-04T14:00:00Z", "contact-" + testSuffix + "@example.test")), MAP);
        assertEquals(201, created.getStatusCode().value());
        assertEquals(1, countBookings(roomId, "2027-01-04T13:00:00Z", "2027-01-04T14:00:00Z"));
        assertEquals(200, staff.getForEntity(url("/api/bookings/upcoming?scope=all"), String.class)
                .getStatusCode().value());

        int countBefore = jdbc.queryForObject("SELECT count(*) FROM classrooms", Integer.class);
        Map<String, Object> mutation = Map.of("name", "Denied staff change", "seatingCapacity", 5,
                "equipment", List.of(), "accessible", false);
        for (HttpMethod method : List.of(HttpMethod.POST, HttpMethod.PUT, HttpMethod.DELETE)) {
            String path = "/api/classrooms" + (method == HttpMethod.POST ? "" : "/" + roomId);
            var denied = staff.exchange(url(path), method, new HttpEntity<>(mutation), MAP);
            assertEquals(403, denied.getStatusCode().value());
            assertEquals("Access denied.", denied.getBody().get("error"));
        }
        assertEquals(countBefore, jdbc.queryForObject("SELECT count(*) FROM classrooms", Integer.class));
        assertEquals(tutoringRoomName(testSuffix), jdbc.queryForObject(
                "SELECT name FROM classrooms WHERE classroom_id = ?", String.class, UUID.fromString(roomId)));
        assertEquals(200, staff.getForEntity(url("/api/auth/me"), String.class).getStatusCode().value());
    }

    private ResponseEntity<Map<String, Object>> concurrentPost(CountDownLatch ready, CountDownLatch start,
                                                               Map<String, Object> request) throws Exception {
        ready.countDown();
        assertTrue(start.await(5, TimeUnit.SECONDS));
        return postMap("/api/bookings", request);
    }

    private Map<String, Object> createCustomer(String email) {
        ResponseEntity<Map<String, Object>> response = postMap("/api/customers",
                Map.of("type", "INDIVIDUAL", "name", "Learner " + email, "email", email));
        assertEquals(201, response.getStatusCode().value());
        return response.getBody();
    }

    private Map<String, Object> createClassroom(String name, int capacity) {
        ResponseEntity<Map<String, Object>> response = postMap("/api/classrooms",
                Map.of("name", name, "seatingCapacity", capacity, "equipment", List.of(), "accessible", true));
        assertEquals(201, response.getStatusCode().value());
        return response.getBody();
    }

    private Map<String, Object> booking(String customerId, String classroomId, String startsAt,
                                       String endsAt, String bookingUserEmail) {
        return Map.of("customerId", customerId, "classroomId", classroomId,
                "bookingUserName", "Tutor Contact", "bookingUserEmail", bookingUserEmail,
                "startsAt", startsAt, "endsAt", endsAt, "minCapacity", 1,
                "accessible", false, "equipment", List.of(), "comments", "Integration fixture");
    }

    private int countBookings(String classroomId, String startsAt, String endsAt) {
        return jdbc.queryForObject("""
                SELECT count(*) FROM bookings
                WHERE classroom_id = ? AND starts_at >= ?::timestamptz AND ends_at <= ?::timestamptz
                """, Integer.class, UUID.fromString(classroomId), startsAt, endsAt);
    }

    private ResponseEntity<Map<String, Object>> postMap(String path, Map<String, Object> request) {
        return http.exchange(url(path), HttpMethod.POST, new HttpEntity<>(request), MAP);
    }

    private String url(String path) {
        return "http://127.0.0.1:" + port + path;
    }

    private String learnerEmail(String suffix) {
        return "learner-" + suffix + "@example.test";
    }

    private String concurrentEmail(String suffix) {
        return "concurrent-" + suffix + "@example.test";
    }

    private String tutoringRoomName(String suffix) {
        return "Tutoring room " + suffix;
    }

    private String concurrentRoomName(String suffix) {
        return "Concurrent room " + suffix;
    }
}
