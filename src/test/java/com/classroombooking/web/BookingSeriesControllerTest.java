package com.classroombooking.web;

import com.classroombooking.application.booking.*;
import com.classroombooking.application.roomsearch.RoomRequirementsFactory;
import com.classroombooking.domain.model.*;
import com.classroombooking.web.controller.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class BookingSeriesControllerTest {
    BookingSeriesService service;
    MockMvc mvc;
    UUID id = UUID.randomUUID();
    String body;

    @BeforeEach void setup() {
        service = mock(BookingSeriesService.class);
        var requirements = mock(RoomRequirementsFactory.class);
        when(requirements.create(anyInt(), any(), anyBoolean())).thenReturn(new RoomRequirements(1, Set.of(), false));
        mvc = MockMvcBuilders.standaloneSetup(new BookingSeriesController(service, requirements))
                .setControllerAdvice(new ApiExceptionAdvice()).build();
        body = """
                {"booking":{"customerId":"%s","classroomId":"%s","bookingUserName":"Alice",
                  "bookingUserEmail":"alice@example.test","startsAt":"2027-01-01T10:00:00Z",
                  "endsAt":"2027-01-01T11:00:00Z","equipment":["Projector"]},
                 "recurrence":{"frequency":"DAILY","count":3,"timeZone":"UTC"}}
                """.formatted(id, id);
    }

    @Test void createsAndRetrievesSeriesAndCancelsFuture() throws Exception {
        var result = new BookingSeries(id, new RecurrenceRule(RecurrenceRule.Frequency.DAILY, 3, "UTC"), List.of(id));
        when(service.create(any(), any(), eq("operator"))).thenReturn(result);
        when(service.get(id)).thenReturn(result);
        when(service.cancelFuture(eq(id), any(), eq("operator"))).thenReturn(2);
        mvc.perform(post("/api/booking-series").principal(() -> "operator").contentType("application/json").content(body))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.id").value(id.toString()));
        mvc.perform(get("/api/booking-series/" + id)).andExpect(status().isOk())
                .andExpect(jsonPath("$.bookingIds[0]").value(id.toString()));
        mvc.perform(post("/api/booking-series/" + id + "/cancel-future").principal(() -> "operator")
                .contentType("application/json").content("{\"from\":\"2027-01-01T10:00:00Z\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.cancelled").value(2));
    }

    @Test void validatesNestedBookingRuleAndCutoff() throws Exception {
        for (String invalid : List.of("{}", body.replace("\"DAILY\"", "\"YEARLY\""),
                body.replace("\"count\":3", "\"count\":0"), body.replace("\"UTC\"", "\"invalid\""),
                body.replace("alice@example.test", "invalid"), body.replace("\"startsAt\":\"2027-01-01T10:00:00Z\"", "\"startsAt\":null"),
                body.replace("\"equipment\":[\"Projector\"]", "\"minCapacity\":-1"))) {
            mvc.perform(post("/api/booking-series").principal(() -> "operator")
                    .contentType("application/json").content(invalid)).andExpect(status().isBadRequest());
        }
        mvc.perform(post("/api/booking-series/" + id + "/cancel-future").principal(() -> "operator")
                .contentType("application/json").content("{}")) .andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }

    @Test void mapsConflictAndMissingSeries() throws Exception {
        when(service.create(any(), any(), anyString())).thenThrow(new BookingDuplicateException("Conflict"));
        mvc.perform(post("/api/booking-series").principal(() -> "operator").contentType("application/json").content(body))
                .andExpect(status().isConflict());
        when(service.get(id)).thenThrow(new BookingNotFoundException());
        mvc.perform(get("/api/booking-series/" + id)).andExpect(status().isNotFound());
    }
}
