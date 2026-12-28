package com.classroombooking.web;

import com.classroombooking.application.booking.*;
import com.classroombooking.application.persistence.*;
import com.classroombooking.web.controller.BookingLifecycleController;
import com.classroombooking.web.security.*;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.security.core.userdetails.UserDetailsService;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(BookingLifecycleController.class)
@Import({WebSecurityConfig.class, AccountConfig.class})
class BookingLifecycleValidationTest {
    @Autowired MockMvc mvc;
    @MockitoBean BookingLifecycleService lifecycle;
    @MockitoBean UserDetailsService accounts;
    private final String path = "/api/bookings/" + UUID.randomUUID();

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"version\":-1}", "{\"version\":null}", "{\"version\":\"bad\"}", "broken"})
    void rejectsInvalidCancellation(String body) throws Exception {
        mvc.perform(post(path + "/cancel").with(user("staff").roles("STAFF")).with(csrf())
                .contentType("application/json").content(body)).andExpect(status().isBadRequest());
        verifyNoInteractions(lifecycle);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"version\":0}", "{\"version\":0,\"classroomId\":\"bad\"}",
            "{\"version\":0,\"startsAt\":\"bad\"}"})
    void rejectsIncompleteOrMalformedReschedule(String body) throws Exception {
        mvc.perform(post(path + "/reschedule").with(user("admin").roles("ADMIN")).with(csrf())
                .contentType("application/json").content(body)).andExpect(status().isBadRequest());
        verifyNoInteractions(lifecycle);
    }

    @Test void mapsMissingAndStaleAndPersistenceFailuresSafely() throws Exception {
        when(lifecycle.get(any())).thenThrow(new BookingNotFoundException());
        mvc.perform(get(path).with(user("staff").roles("STAFF"))).andExpect(status().isNotFound());
        when(lifecycle.cancel(any(), anyLong(), anyString())).thenThrow(new ConcurrentUpdateException());
        mvc.perform(post(path + "/cancel").with(user("staff").roles("STAFF")).with(csrf())
                .contentType("application/json").content("{\"version\":0}"))
                .andExpect(status().isConflict());
        doThrow(new PersistenceException("private SQL", new RuntimeException())).when(lifecycle).get(any());
        mvc.perform(get(path).with(user("staff").roles("STAFF"))).andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.error").value("Unable to complete the request. Please try again later."));
    }
}
