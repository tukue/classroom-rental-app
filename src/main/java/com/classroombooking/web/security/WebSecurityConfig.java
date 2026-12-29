package com.classroombooking.web.security;

import jakarta.servlet.DispatcherType;
import java.time.Clock;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.ObjectPostProcessor;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.security.core.session.SessionRegistryImpl;
import org.springframework.security.web.session.HttpSessionEventPublisher;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.AndRequestMatcher;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.authentication.AnonymousAuthenticationToken;

/** Explicit staff/admin permissions for the session-authenticated web application. */
@Configuration(proxyBeanMethods = false)
public class WebSecurityConfig {
    @Bean
    LoginAttemptThrottle loginAttemptThrottle(
            @Value("${app.security.login-throttling.max-failures:5}") int maxFailures,
            @Value("${app.security.login-throttling.failure-window:15m}") Duration failureWindow,
            @Value("${app.security.login-throttling.block-duration:15m}") Duration blockDuration,
            @Value("${app.security.login-throttling.max-tracked-keys:10000}") int maxTrackedKeys) {
        return new LoginAttemptThrottle(maxFailures, failureWindow, blockDuration, maxTrackedKeys, Clock.systemUTC());
    }

    @Bean
    SessionRegistry sessionRegistry() {
        return new SessionRegistryImpl();
    }

    @Bean
    HttpSessionEventPublisher httpSessionEventPublisher() {
        return new HttpSessionEventPublisher();
    }

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, SessionRegistry sessionRegistry,
                                            LoginAttemptThrottle loginAttemptThrottle) throws Exception {
        return http
                // Keep identity and CSRF responses out of browser/proxy caches.
                .headers(headers -> headers
                        .cacheControl(Customizer.withDefaults())
                        .contentTypeOptions(Customizer.withDefaults())
                        .referrerPolicy(referrer -> referrer.policy(
                                org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy.STRICT_ORIGIN_WHEN_CROSS_ORIGIN))
                        .contentSecurityPolicy(csp -> csp.policyDirectives(
                                "object-src 'none'; base-uri 'self'; frame-ancestors 'none'; form-action 'self'"))
                        .permissionsPolicy(permissions -> permissions.policy("camera=(), microphone=(), geolocation=()")))
                .sessionManagement(session -> session
                        .sessionFixation(fixation -> fixation.changeSessionId())
                        .maximumSessions(-1)
                        .sessionRegistry(sessionRegistry)
                        .expiredSessionStrategy(event -> {
                            var response = event.getResponse();
                            if (event.getRequest().getRequestURI().startsWith("/api/")) {
                                response.setStatus(401);
                                response.setContentType("application/json");
                                response.getWriter().write("{\"error\":\"Your session has ended. Please sign in again.\"}");
                            } else {
                                response.sendRedirect("/login?expired");
                            }
                        }))
                .authorizeHttpRequests(access -> access
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers(HttpMethod.GET, "/login", "/api/auth/csrf", "/app.js", "/styles.css").permitAll()
                        .requestMatchers(HttpMethod.POST, "/login").permitAll()
                        .requestMatchers(HttpMethod.GET, "/", "/index.html", "/api/auth/me",
                                "/api/customers", "/api/classrooms", "/api/equipment",
                                "/api/rooms/search", "/api/booking-series/{id}", "/api/bookings/upcoming", "/api/bookings/{id}", "/api/bookings/{id}/history").hasAnyRole("STAFF", "ADMIN")
                        .requestMatchers(HttpMethod.POST, "/api/customers", "/api/booking-series", "/api/booking-series/{id}/cancel-future", "/api/bookings", "/api/bookings/{id}/cancel", "/api/bookings/{id}/reschedule").hasAnyRole("STAFF", "ADMIN")
                        .requestMatchers(HttpMethod.PUT, "/api/customers/{id}").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.DELETE, "/api/customers/{id}").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.POST, "/api/classrooms", "/api/equipment").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.PUT, "/api/classrooms/{id}").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.DELETE, "/api/classrooms/{id}").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.GET, "/api/admin/accounts").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.POST, "/api/admin/accounts").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.PUT, "/api/admin/accounts/{username}/password").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.PATCH, "/api/admin/accounts/{username}/enabled").hasRole("ADMIN")
                        .anyRequest().denyAll())
                .addFilterBefore(new LoginThrottleFilter(loginAttemptThrottle), UsernamePasswordAuthenticationFilter.class)
                .formLogin(login -> login
                        .defaultSuccessUrl("/", true)
                        // Customize the filter to redirect failures while preserving the generated login page.
                        .withObjectPostProcessor(new ObjectPostProcessor<UsernamePasswordAuthenticationFilter>() {
                            @Override
                            public <O extends UsernamePasswordAuthenticationFilter> O postProcess(O filter) {
                                filter.setAuthenticationFailureHandler((request, response, failure) -> {
                                    loginAttemptThrottle.recordFailure(request.getParameter("username"),
                                            request.getRemoteAddr());
                                    response.sendRedirect(request.getContextPath() + "/login?error");
                                });
                                filter.setAuthenticationSuccessHandler((request, response, authentication) -> {
                                    loginAttemptThrottle.clear(request.getParameter("username"), request.getRemoteAddr());
                                    response.sendRedirect(request.getContextPath() + "/");
                                });
                                return filter;
                            }
                        }))
                .logout(logout -> logout
                        // SecurityContextHolderFilter runs first and makes session authentication available.
                        // LogoutFilter runs before endpoint authorization, so enforce this guard here.
                        .logoutRequestMatcher(new AndRequestMatcher(
                                PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.POST, "/logout"),
                                request -> {
                                    var authentication = SecurityContextHolder.getContext().getAuthentication();
                                    return authentication != null && authentication.isAuthenticated()
                                            && !(authentication instanceof AnonymousAuthenticationToken);
                                }))
                        .logoutSuccessUrl("/login?logout"))
                .exceptionHandling(errors -> errors
                        .defaultAuthenticationEntryPointFor((request, response, failure) -> {
                            response.setStatus(401);
                            response.setContentType("application/json");
                            response.getWriter().write("{\"error\":\"Authentication required.\"}");
                        }, PathPatternRequestMatcher.withDefaults().matcher("/api/**"))
                        .accessDeniedHandler((request, response, failure) -> {
                            response.setStatus(403);
                            response.setContentType("application/json");
                            response.getWriter().write("{\"error\":\"Access denied.\"}");
                        }))
                .build();
    }
}
