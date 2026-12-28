package com.classroombooking.web.security;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Exercises real form authentication, session persistence, and CSRF filters without a database. */
@WebMvcTest(SessionController.class)
@Import({WebSecurityConfig.class, AccountConfig.class})
class SessionSecurityTest {
    private static final String PASSWORD = "a-long-test-password";
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired PasswordEncoder passwords;
    @Autowired LoginAttemptThrottle loginAttemptThrottle;
    @MockitoBean UserDetailsService accounts;

    @BeforeEach
    void accounts() {
        for (String username : new String[]{"staff@example.test", "admin@example.test", "disabled@example.test",
                "missing@example.test", "throttle@example.test"}) {
            loginAttemptThrottle.clear(username, "127.0.0.1");
            loginAttemptThrottle.clear(username, "192.0.2.55");
        }
        String hash = passwords.encode(PASSWORD);
        when(accounts.loadUserByUsername(anyString())).thenAnswer(invocation -> {
            String username = invocation.getArgument(0);
            if (!username.equals("staff@example.test") && !username.equals("admin@example.test")
                    && !username.equals("disabled@example.test") && !username.equals("throttle@example.test")) {
                throw new UsernameNotFoundException("Invalid credentials.");
            }
            return User.withUsername(username).password(hash).roles(username.startsWith("admin") ? "ADMIN" : "STAFF")
                    .disabled(username.startsWith("disabled")).build();
        });
    }

    @Test
    void anonymousApiGetsJson401AndPageNavigationReachesBuiltInLogin() throws Exception {
        mvc.perform(get("/api/auth/me")).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("Authentication required."))
                .andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("no-store")));
        mvc.perform(get("/api/customers")).andExpect(status().isUnauthorized());
        mvc.perform(get("/").accept("text/html")).andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/login"));
        mvc.perform(get("/login")).andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("name=\"_csrf\"")));
    }

    @Test
    void browserSecurityPolicyCoversLoginAndApiResponses() throws Exception {
        String policy = "object-src 'none'; base-uri 'self'; frame-ancestors 'none'; form-action 'self'";
        mvc.perform(get("/login")).andExpect(status().isOk())
                .andExpect(header().string("Content-Security-Policy", policy))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("Referrer-Policy", "strict-origin-when-cross-origin"))
                .andExpect(header().string("Permissions-Policy", "camera=(), microphone=(), geolocation=()"));
        mvc.perform(get("/api/auth/me")).andExpect(status().isUnauthorized())
                .andExpect(header().string("Content-Security-Policy", policy))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("Referrer-Policy", "strict-origin-when-cross-origin"))
                .andExpect(header().string("Permissions-Policy", "camera=(), microphone=(), geolocation=()"));
        mvc.perform(post("/login")).andExpect(status().isForbidden())
                .andExpect(header().string("Content-Security-Policy", policy));
        mvc.perform(get("/api/auth/me").with(
                        org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors
                                .user("staff@example.test").roles("STAFF")))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Security-Policy", policy));
    }

    @ParameterizedTest
    @ValueSource(strings = {"STAFF", "ADMIN"})
    void loginRotatesSessionExposesOnlyIdentityAndLogoutRevokesAccess(String role) throws Exception {
        String username = role.toLowerCase(java.util.Locale.ROOT) + "@example.test";
        MvcResult csrfResult = mvc.perform(get("/api/auth/csrf")).andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("no-store")))
                .andExpect(header().string("Pragma", "no-cache"))
                .andExpect(header().string("Expires", "0")).andReturn();
        MockHttpSession session = (MockHttpSession) csrfResult.getRequest().getSession(false);
        String oldId = session.getId();
        JsonNode token = json.readTree(csrfResult.getResponse().getContentAsString());
        mvc.perform(post("/login").session(session).param("username", username)
                        .param("password", PASSWORD).param(token.get("parameterName").asText(), token.get("token").asText()))
                .andExpect(redirectedUrl("/"));
        assertNotEquals(oldId, session.getId());
        mvc.perform(get("/api/auth/me").session(session)).andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value(username))
                .andExpect(jsonPath("$.roles[0]").value(role))
                .andExpect(jsonPath("$.password").doesNotExist())
                .andExpect(jsonPath("$.passwordHash").doesNotExist())
                .andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("no-store")))
                .andExpect(header().string("Pragma", "no-cache"))
                .andExpect(header().string("Expires", "0"));
        // Pre-login tokens are cleared by Spring after successful authentication.
        mvc.perform(post("/logout").session(session)
                        .header(token.get("headerName").asText(), token.get("token").asText()))
                .andExpect(status().isForbidden());
        mvc.perform(post("/logout").session(session)).andExpect(status().isForbidden());
        JsonNode fresh = json.readTree(mvc.perform(get("/api/auth/csrf").session(session))
                .andReturn().getResponse().getContentAsString());
        mvc.perform(post("/logout").session(session)
                        .header(fresh.get("headerName").asText(), fresh.get("token").asText()))
                .andExpect(redirectedUrl("/login?logout"));
        assertTrue(session.isInvalid());
        mvc.perform(get("/api/auth/me")).andExpect(status().isUnauthorized());
    }

    @Test
    void loginAndBusinessWritesRequireCsrf() throws Exception {
        mvc.perform(post("/login").param("username", "staff@example.test").param("password", PASSWORD))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/customers").contentType("application/json").content("{}"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.error").value("Access denied."));
    }

    @Test
    void wrongPasswordUnknownAndDisabledAccountsReceiveSameFailure() throws Exception {
        for (String username : new String[]{"staff@example.test", "missing@example.test", "disabled@example.test"}) {
            MvcResult result = mvc.perform(get("/api/auth/csrf")).andReturn();
            JsonNode token = json.readTree(result.getResponse().getContentAsString());
            MockHttpSession session = (MockHttpSession) result.getRequest().getSession(false);
            mvc.perform(post("/login").session(session).param("username", username)
                            .param("password", username.startsWith("staff") ? "wrong" : PASSWORD)
                            .param(token.get("parameterName").asText(), token.get("token").asText()))
                    .andExpect(redirectedUrl("/login?error"));
            // Follow the redirect: the generated error page must be public and render the same message.
            mvc.perform(get("/login?error").session(session).accept("text/html"))
                    .andExpect(status().isOk())
                    .andExpect(content().string(org.hamcrest.Matchers.containsString("Invalid credentials")));
            mvc.perform(get("/api/auth/me").session(session)).andExpect(status().isUnauthorized());
        }
    }

    @Test
    void repeatedFailuresTemporarilyBlockLoginBeforePasswordVerification() throws Exception {
        clearInvocations(accounts);
        for (int attempt = 0; attempt < 5; attempt++) {
            mvc.perform(post("/login").with(org.springframework.security.test.web.servlet.request
                                    .SecurityMockMvcRequestPostProcessors.csrf())
                            .with(request -> {
                                request.setRemoteAddr("192.0.2.55");
                                return request;
                            })
                            .param("username", "throttle@example.test").param("password", "wrong"))
                    .andExpect(redirectedUrl("/login?error"));
        }
        assertTrue(loginAttemptThrottle.isBlocked("throttle@example.test", "192.0.2.55"));

        mvc.perform(post("/login").with(org.springframework.security.test.web.servlet.request
                                .SecurityMockMvcRequestPostProcessors.csrf())
                        .with(request -> {
                            request.setRemoteAddr("192.0.2.55");
                            return request;
                        })
                        .param("username", "throttle@example.test").param("password", PASSWORD))
                .andExpect(redirectedUrl("/login?error"));
        verify(accounts, times(5)).loadUserByUsername("throttle@example.test");
    }
}
