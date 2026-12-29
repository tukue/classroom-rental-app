package com.classroombooking.web;

import com.classroombooking.application.equipment.*;
import com.classroombooking.application.persistence.PersistenceException;
import com.classroombooking.domain.model.Equipment;
import com.classroombooking.web.controller.EquipmentCatalogController;
import com.classroombooking.web.security.*;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(EquipmentCatalogController.class)
@Import({WebSecurityConfig.class, AccountConfig.class})
class EquipmentCatalogControllerTest {
    @Autowired MockMvc mvc;
    @MockitoBean EquipmentCatalogService catalog;
    @MockitoBean UserDetailsService accounts;

    @Test void returnsCreatedEquipmentDto() throws Exception {
        UUID id = UUID.randomUUID();
        when(catalog.create("Camera")).thenReturn(new Equipment(id, "CAMERA"));
        mvc.perform(post("/api/equipment").with(user("admin").roles("ADMIN")).with(csrf())
                .contentType("application/json").content("{\"name\":\"Camera\"}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.id").value(id.toString()))
                .andExpect(jsonPath("$.name").value("CAMERA"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"name\":null}", "{\"name\":\" \"}", "broken", "[]"})
    void rejectsMalformedAndMissingNames(String body) throws Exception {
        mvc.perform(post("/api/equipment").with(user("admin").roles("ADMIN")).with(csrf())
                .contentType("application/json").content(body)).andExpect(status().isBadRequest());
        verifyNoInteractions(catalog);
    }

    @Test void rejectsOverlongNamesBeforeCallingService() throws Exception {
        mvc.perform(post("/api/equipment").with(user("admin").roles("ADMIN")).with(csrf())
                .contentType("application/json").content("{\"name\":\"" + "x".repeat(101) + "\"}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(catalog);
    }

    @Test void mapsDuplicateAndValidationErrorsAndSafePersistenceFailure() throws Exception {
        doThrow(new EquipmentAlreadyExistsException()).when(catalog).create(anyString());
        request().andExpect(status().isConflict()).andExpect(jsonPath("$.error").value("An equipment type with that name already exists."));
        doThrow(new IllegalArgumentException("Invalid equipment name.")).when(catalog).create(anyString());
        request().andExpect(status().isBadRequest());
        doThrow(new PersistenceException("Equipment could not be saved. Please try again.", new RuntimeException("private SQL")))
                .when(catalog).create(anyString());
        request().andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.error").value("Unable to complete the request. Please try again later."));
    }

    private org.springframework.test.web.servlet.ResultActions request() throws Exception {
        return mvc.perform(post("/api/equipment").with(user("admin").roles("ADMIN")).with(csrf())
                .contentType("application/json").content("{\"name\":\"Camera\"}"));
    }
}
