package com.classroombooking.web.security;

import com.classroombooking.application.booking.BookingScheduleService;
import com.classroombooking.application.booking.BookingService;
import com.classroombooking.application.classroom.ClassroomService;
import com.classroombooking.application.customer.CustomerService;
import com.classroombooking.application.roomsearch.RoomRequirementsFactory;
import com.classroombooking.application.roomsearch.RoomSearchService;
import com.classroombooking.domain.model.*;
import com.classroombooking.web.controller.*;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Checks real endpoint mappings through the production authorization and CSRF filters. */
@WebMvcTest({CustomerController.class, ClassroomController.class, RoomSearchController.class,
        BookingController.class, BookingSeriesController.class, EquipmentCatalogController.class,
        BookingLifecycleController.class, BookingScheduleController.class,
        SessionController.class, AdminAccountController.class})
@Import({WebSecurityConfig.class, AccountConfig.class})
class EndpointAuthorizationTest {
    private static final UUID ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final String ROOM = "{\"name\":\"Room A\",\"seatingCapacity\":10,\"equipment\":[],\"accessible\":false}";
    private static final String CUSTOMER = "{\"type\":\"INDIVIDUAL\",\"name\":\"Alice\",\"email\":\"alice@example.test\"}";
    private static final String BOOKING = """
            {"customerId":"%s","classroomId":"%s","bookingUserName":"Alice",
             "bookingUserEmail":"alice@example.test","startsAt":"2027-01-04T09:00:00Z",
             "endsAt":"2027-01-04T10:00:00Z","minCapacity":1,"equipment":[]}
            """.formatted(ID, ID);
    @Autowired MockMvc mvc;
    @MockitoBean CustomerService customers;
    @MockitoBean ClassroomService classrooms;
    @MockitoBean com.classroombooking.application.equipment.EquipmentCatalogService equipment;
    @MockitoBean RoomSearchService search;
    @MockitoBean RoomRequirementsFactory requirements;
    @MockitoBean BookingService bookings;
    @MockitoBean com.classroombooking.application.booking.BookingSeriesService series;
    @MockitoBean com.classroombooking.application.booking.BookingLifecycleService lifecycle;
    @MockitoBean BookingScheduleService schedules;
    @MockitoBean UserDetailsService accounts;
    @MockitoBean AccountManagementService accountManagement;

    record Endpoint(String method, String path, String body, boolean adminOnly, int status) {
        MockHttpServletRequestBuilder request() {
            return org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                    .request(HttpMethod.valueOf(method), path).with(csrf())
                    .contentType("application/json").content(body);
        }
    }

    static List<Endpoint> endpoints() {
        return List.of(
                new Endpoint("GET", "/api/auth/me", "", false, 200),
                new Endpoint("GET", "/api/admin/accounts", "", true, 200),
                new Endpoint("POST", "/api/admin/accounts",
                        "{\"username\":\"staff@example.test\",\"password\":\"a sufficiently long password\",\"role\":\"STAFF\"}", true, 201),
                new Endpoint("PUT", "/api/admin/accounts/staff@example.test/password",
                        "{\"password\":\"a replacement password\"}", true, 204),
                new Endpoint("PATCH", "/api/admin/accounts/staff@example.test/enabled",
                        "{\"enabled\":false}", true, 200),
                new Endpoint("GET", "/api/customers", "", false, 200),
                new Endpoint("POST", "/api/customers", CUSTOMER, false, 201),
                new Endpoint("PUT", "/api/customers/" + ID, CUSTOMER, true, 200),
                new Endpoint("DELETE", "/api/customers/" + ID, "", true, 204),
                new Endpoint("GET", "/api/classrooms", "", false, 200),
                new Endpoint("GET", "/api/equipment", "", false, 200),
                new Endpoint("POST", "/api/equipment", "{\"name\":\"Camera\"}", true, 201),
                new Endpoint("GET", "/api/rooms/search?minCapacity=1&startsAt=2027-01-04T09:00:00Z&endsAt=2027-01-04T10:00:00Z", "", false, 200),
                new Endpoint("POST", "/api/bookings", BOOKING, false, 201),
                new Endpoint("POST", "/api/booking-series", "{\"booking\":" + BOOKING
                        + ",\"recurrence\":{\"frequency\":\"DAILY\",\"count\":3,\"timeZone\":\"UTC\"}}", false, 201),
                new Endpoint("GET", "/api/booking-series/" + ID, "", false, 200),
                new Endpoint("POST", "/api/booking-series/" + ID + "/cancel-future",
                        "{\"from\":\"2027-01-04T09:00:00Z\"}", false, 200),
                new Endpoint("GET", "/api/bookings/upcoming", "", false, 200),
                new Endpoint("GET", "/api/bookings/" + ID, "", false, 200),
                new Endpoint("GET", "/api/bookings/" + ID + "/history", "", false, 200),
                new Endpoint("POST", "/api/bookings/" + ID + "/cancel", "{\"version\":0}", false, 200),
                new Endpoint("POST", "/api/bookings/" + ID + "/reschedule",
                        "{\"version\":0,\"classroomId\":\"" + ID + "\",\"startsAt\":\"2027-01-05T09:00:00Z\",\"endsAt\":\"2027-01-05T10:00:00Z\"}", false, 200),
                new Endpoint("POST", "/api/classrooms", ROOM, true, 201),
                new Endpoint("PUT", "/api/classrooms/" + ID, ROOM, true, 200),
                new Endpoint("DELETE", "/api/classrooms/" + ID, "", true, 204));
    }

    static Stream<Arguments> permittedEndpoints() {
        return endpoints().stream().flatMap(endpoint ->
                (endpoint.adminOnly() ? Stream.of("ADMIN") : Stream.of("STAFF", "ADMIN"))
                        .map(role -> Arguments.of(endpoint, role)));
    }

    static Stream<Endpoint> adminEndpoints() {
        return endpoints().stream().filter(Endpoint::adminOnly);
    }

    @BeforeEach
    void responses() {
        var revision = new BookingRevision(new Booking(ID, ID, ID, ID,
                OffsetDateTime.parse("2027-01-04T09:00:00Z"), OffsetDateTime.parse("2027-01-04T10:00:00Z"), ""),
                "ACTIVE", 0, "CREATED", "operator@example.test", OffsetDateTime.now());
        when(lifecycle.get(ID)).thenReturn(revision);
        when(lifecycle.history(ID)).thenReturn(List.of(revision));
        when(lifecycle.cancel(eq(ID), eq(0L), anyString())).thenReturn(revision);
        when(lifecycle.reschedule(eq(ID), eq(0L), eq(ID), any(), any(), anyString())).thenReturn(revision);
        when(equipment.create("Camera")).thenReturn(new Equipment(ID, "CAMERA"));
        Classroom room = new Classroom(ID, "Room A", 10, Set.of(), false);
        AccountStore.StaffAccount staffAccount = new AccountStore.StaffAccount(
                "staff@example.test", "STAFF", true, OffsetDateTime.parse("2026-12-01T00:00:00Z"));
        when(accountManagement.list()).thenReturn(List.of(staffAccount));
        when(accountManagement.create(anyString(), anyString(), anyString())).thenReturn(staffAccount);
        when(accountManagement.setEnabled(anyString(), anyBoolean(), anyString())).thenReturn(staffAccount);
        when(customers.registerIndividual(anyString(), anyString()))
                .thenReturn(new IndividualCustomer(ID, "Alice", "alice@example.test", 1));
        when(customers.update(eq(ID), anyString(), anyString(), anyString()))
                .thenReturn(new IndividualCustomer(ID, "Alice", "alice@example.test", 1));
        when(classrooms.create(anyString(), anyInt(), anyList(), anyBoolean())).thenReturn(room);
        when(classrooms.update(any(), anyString(), anyInt(), anyList(), anyBoolean())).thenReturn(room);
        when(requirements.create(anyInt(), any(), anyBoolean())).thenReturn(new RoomRequirements(1, Set.of(), false));
        when(bookings.createBooking(any(), anyString())).thenReturn(new Booking(ID, ID, ID, ID,
                OffsetDateTime.parse("2027-01-04T09:00:00Z"), OffsetDateTime.parse("2027-01-04T10:00:00Z"), ""));
    }

    @ParameterizedTest
    @MethodSource("permittedEndpoints")
    void supportedRoleCanUseItsEndpoints(Endpoint endpoint, String role) throws Exception {
        mvc.perform(endpoint.request().with(user("operator@example.test").roles(role)))
                .andExpect(status().is(endpoint.status()));
    }

    @ParameterizedTest
    @MethodSource("endpoints")
    void anonymousCannotReachBusinessEndpointsEvenWithCsrf(Endpoint endpoint) throws Exception {
        mvc.perform(endpoint.request()).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("Authentication required."));
        noBusinessCalls();
    }

    @ParameterizedTest
    @MethodSource("endpoints")
    void unsupportedRoleCannotUseBusinessEndpoints(Endpoint endpoint) throws Exception {
        mvc.perform(endpoint.request().with(user("other@example.test").roles("OTHER")))
                .andExpect(status().isForbidden());
        noBusinessCalls();
    }

    @ParameterizedTest
    @MethodSource("adminEndpoints")
    void staffCannotUseAdminOnlyEndpoints(Endpoint endpoint) throws Exception {
        mvc.perform(endpoint.request().with(user("staff@example.test").roles("STAFF")))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.error").value("Access denied."));
        noBusinessCalls();
    }

    @ParameterizedTest
    @CsvSource({"GET,/api/unknown", "POST,/api/accounts", "GET,/api/accounts", "PUT,/api/customers",
            "POST,/api/rooms/search", "PATCH,/api/classrooms/1",
            "GET,/api/classrooms/1", "DELETE,/api/classrooms/1/extra", "POST,/app.js", "HEAD,/api/customers"})
    void evenAdministratorsCannotUseUnlistedRoutesOrMethods(String method, String path) throws Exception {
        mvc.perform(request(HttpMethod.valueOf(method), path).with(user("admin").roles("ADMIN"))
                        .with(csrf()).contentType("application/json").content("{}"))
                .andExpect(status().isForbidden());
        noBusinessCalls();
    }

    @ParameterizedTest
    @ValueSource(strings = {"/app.js", "/styles.css", "/login", "/login?error", "/api/auth/csrf"})
    void publicResourcesAreExplicitlyAvailable(String path) throws Exception {
        mvc.perform(get(path)).andExpect(status().isOk());
    }

    @Test
    void authenticationAndCsrfRemainRequiredForLogoutAndWrites() throws Exception {
        mvc.perform(post("/logout").with(csrf()).accept("application/json")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/classrooms").with(user("admin").roles("ADMIN"))
                        .contentType("application/json").content(ROOM))
                .andExpect(status().isForbidden());
        noBusinessCalls();
    }

    @ParameterizedTest
    @ValueSource(strings = {"STAFF", "ADMIN"})
    void authenticatedSessionCanLogoutAndLosesProtectedAccess(String role) throws Exception {
        MockHttpSession session = new MockHttpSession();
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(new UsernamePasswordAuthenticationToken("operator@example.test", null,
                AuthorityUtils.createAuthorityList("ROLE_" + role)));
        session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY, context);

        // Load authentication from a stored session, not a request-local mock user.
        mvc.perform(get("/api/auth/me").session(session)).andExpect(status().isOk());
        mvc.perform(post("/logout").session(session)).andExpect(status().isForbidden());
        org.junit.jupiter.api.Assertions.assertFalse(session.isInvalid());
        mvc.perform(get("/api/auth/me").session(session)).andExpect(status().isOk());
        mvc.perform(post("/logout").session(session).with(csrf()))
                .andExpect(redirectedUrl("/login?logout"));
        org.junit.jupiter.api.Assertions.assertTrue(session.isInvalid());
        mvc.perform(get("/api/auth/me")).andExpect(status().isUnauthorized());
        noBusinessCalls();
    }

    @ParameterizedTest
    @ValueSource(strings = {"cancel", "reschedule"})
    void lifecycleWritesRequireCsrf(String operation) throws Exception {
        mvc.perform(post("/api/bookings/" + ID + "/" + operation).with(user("staff").roles("STAFF"))
                .contentType("application/json").content("{\"version\":0}"))
                .andExpect(status().isForbidden());
        noBusinessCalls();
    }

    @Test
    void csrfSessionWithoutAuthenticationCannotLogout() throws Exception {
        MockHttpSession session = new MockHttpSession();
        mvc.perform(post("/logout").session(session).with(csrf()).accept("application/json"))
                .andExpect(status().isUnauthorized());
        org.junit.jupiter.api.Assertions.assertFalse(session.isInvalid());
        noBusinessCalls();
    }

    @Test void equipmentCreationRequiresCsrf() throws Exception {
        mvc.perform(post("/api/equipment").with(user("admin").roles("ADMIN"))
                .contentType("application/json").content("{\"name\":\"Camera\"}"))
                .andExpect(status().isForbidden());
        noBusinessCalls();
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/booking-series", "/api/booking-series/00000000-0000-0000-0000-000000000001/cancel-future"})
    void seriesWritesRequireCsrf(String path) throws Exception {
        mvc.perform(post(path).with(user("staff").roles("STAFF"))
                .contentType("application/json").content("{}"))
                .andExpect(status().isForbidden());
        noBusinessCalls();
    }

    private void noBusinessCalls() {
        verifyNoInteractions(customers, classrooms, search, requirements, bookings, schedules,
                accountManagement, lifecycle, series, equipment);
    }
}
