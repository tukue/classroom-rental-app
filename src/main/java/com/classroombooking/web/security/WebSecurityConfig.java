package com.classroombooking.web.security;

import jakarta.servlet.DispatcherType;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.ObjectPostProcessor;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.AndRequestMatcher;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.authentication.AnonymousAuthenticationToken;

/** Explicit staff/admin permissions for the session-authenticated web application. */
@Configuration(proxyBeanMethods = false)
public class WebSecurityConfig {
    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        return http
                // Keep identity and CSRF responses out of browser/proxy caches.
                .headers(headers -> headers
                        .cacheControl(Customizer.withDefaults())
                        .referrerPolicy(referrer -> referrer.policy(
                                org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy.STRICT_ORIGIN_WHEN_CROSS_ORIGIN))
                        .permissionsPolicy(permissions -> permissions.policy("camera=(), microphone=(), geolocation=()"))
                        .contentSecurityPolicy(csp -> csp.policyDirectives(
                                "object-src 'none'; base-uri 'self'; frame-ancestors 'none'; form-action 'self'")))
                .sessionManagement(session -> session
                        .sessionFixation(fixation -> fixation.migrateSession()))
                .authorizeHttpRequests(access -> access
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers(HttpMethod.GET, "/login", "/api/auth/csrf", "/app.js", "/styles.css").permitAll()
                        .requestMatchers(HttpMethod.POST, "/login").permitAll()
                        .requestMatchers(HttpMethod.GET, "/", "/index.html", "/api/auth/me",
                                "/api/customers", "/api/classrooms", "/api/equipment",
                                "/api/rooms/search", "/api/bookings/upcoming").hasAnyRole("STAFF", "ADMIN")
                        .requestMatchers(HttpMethod.POST, "/api/customers", "/api/bookings").hasAnyRole("STAFF", "ADMIN")
                        .requestMatchers(HttpMethod.POST, "/api/classrooms").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.PUT, "/api/classrooms/{id}").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.DELETE, "/api/classrooms/{id}").hasRole("ADMIN")
                        .anyRequest().denyAll())
                .formLogin(login -> login
                        .defaultSuccessUrl("/", true)
                        .failureUrl("/login?error")
                        // Setting formLogin.failureHandler clears the generated page's failure URL.
                        // Customize the filter instead, preserving the public generated error page.
                        .withObjectPostProcessor(new ObjectPostProcessor<UsernamePasswordAuthenticationFilter>() {
                            @Override
                            public <O extends UsernamePasswordAuthenticationFilter> O postProcess(O filter) {
                                filter.setAuthenticationFailureHandler((request, response, failure) ->
                                        response.sendRedirect("/login?error"));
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
