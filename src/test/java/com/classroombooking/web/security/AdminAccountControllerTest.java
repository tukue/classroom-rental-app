package com.classroombooking.web.security;

import java.time.OffsetDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AdminAccountController.class)
@Import({WebSecurityConfig.class, AccountConfig.class})
class AdminAccountControllerTest {
    @Autowired MockMvc mvc;
    @MockitoBean AccountManagementService accounts;
    @MockitoBean org.springframework.security.core.userdetails.UserDetailsService userDetailsService;

    @Test
    void onlyAdminsCanReadAndManageStaffAccounts() throws Exception {
        when(accounts.list()).thenReturn(List.of(new AccountStore.StaffAccount("staff@example.test", "STAFF",
                true, OffsetDateTime.parse("2026-01-01T00:00:00Z"))));

        mvc.perform(get("/api/admin/accounts"))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/admin/accounts").with(user("staff@example.test").roles("STAFF")))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/accounts").with(user("admin@example.test").roles("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].username").value("staff@example.test"))
                .andExpect(jsonPath("$[0].passwordHash").doesNotExist());
        verify(accounts).list();
    }

    @Test
    void staffCannotCreateResetOrDisableAccounts() throws Exception {
        var staff = user("staff@example.test").roles("STAFF");
        mvc.perform(post("/api/admin/accounts").with(staff).with(csrf())
                        .contentType("application/json")
                        .content("{\"username\":\"new@example.test\",\"password\":\"a sufficiently long password\",\"role\":\"STAFF\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(put("/api/admin/accounts/staff@example.test/password").with(staff).with(csrf())
                        .contentType("application/json").content("{\"password\":\"a sufficiently long password\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(patch("/api/admin/accounts/staff@example.test/enabled").with(staff).with(csrf())
                        .contentType("application/json").content("{\"enabled\":false}"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(accounts);
    }

    @Test
    void adminsCanCreateAccountsAndInvalidDataIsRejectedBeforeServiceCall() throws Exception {
        var admin = user("admin@example.test").roles("ADMIN");
        when(accounts.create("new@example.test", "a sufficiently long password", "STAFF"))
                .thenReturn(new AccountStore.StaffAccount("new@example.test", "STAFF", true,
                        OffsetDateTime.parse("2026-01-01T00:00:00Z")));

        mvc.perform(post("/api/admin/accounts").with(admin).with(csrf()).contentType("application/json")
                        .content("{\"username\":\"new@example.test\",\"password\":\"a sufficiently long password\",\"role\":\"STAFF\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.username").value("new@example.test"))
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
        mvc.perform(post("/api/admin/accounts").with(admin).with(csrf()).contentType("application/json")
                        .content("{\"username\":\"bad\",\"password\":\"short\",\"role\":\"ROOT\"}"))
                .andExpect(status().isBadRequest());
        verify(accounts).create("new@example.test", "a sufficiently long password", "STAFF");
    }
}
