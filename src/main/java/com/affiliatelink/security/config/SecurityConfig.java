package com.affiliatelink.security.config;

import com.affiliatelink.security.authentication.CustomUserDetailsService;
import com.affiliatelink.security.authentication.JwtAuthenticationFilter;
import com.affiliatelink.security.authentication.JwtService;
import com.affiliatelink.security.postback.PostbackTokenService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.URI;

@Configuration
public class SecurityConfig {

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, JwtService jwtService,
                                            CustomUserDetailsService users,
                                            PostbackTokenService postbackTokens,
                                            AuthenticationEntryPoint apiEntryPoint,
                                            AccessDeniedHandler apiAccessDeniedHandler) throws Exception {
        var postbackRequest = PathPatternRequestMatcher.pathPattern(HttpMethod.POST, "/api/v1/postbacks");
        var jwtAuthenticationFilter = new JwtAuthenticationFilter(
                jwtService, users, apiEntryPoint, postbackTokens, postbackRequest);
        return http
                .csrf(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.POST, "/api/advertisers", "/api/publishers",
                                "/api/auth/login", "/api/auth/refresh", "/api/auth/logout").permitAll()
                        .requestMatchers(HttpMethod.GET, "/r/{code}").permitAll()
                        .requestMatchers(HttpMethod.PATCH, "/api/admin/profiles/{id}/status").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.POST, "/api/offres", "/api/offres/{offerId}/campaigns").hasRole("ADVERTISER")
                        .requestMatchers(HttpMethod.POST, "/api/advertisers/me/postback-tokens").hasRole("ADVERTISER")
                        .requestMatchers(postbackRequest).hasAuthority(PostbackTokenService.WRITE_AUTHORITY)
                        .requestMatchers(HttpMethod.POST, "/api/campaigns/{id}/participations").hasRole("PUBLISHER")
                        .requestMatchers(HttpMethod.PUT, "/api/offres/{id}").hasRole("ADVERTISER")
                        .requestMatchers(HttpMethod.PATCH, "/api/campaigns/{id}/status", "/api/commissions/{id}/status").hasRole("ADVERTISER")
                        .requestMatchers(HttpMethod.GET, "/api/publishers/me/dashboard").hasRole("PUBLISHER")
                        .requestMatchers(HttpMethod.GET, "/api/advertisers/me/dashboard").hasRole("ADVERTISER")
                        .requestMatchers(HttpMethod.GET, "/api/advertisers/{id}").access(adminOrProfileOwner())
                        .requestMatchers(HttpMethod.GET, "/api/publishers/{id}").access(adminOrProfileOwner())
                        .requestMatchers(HttpMethod.GET, "/api/publishers", "/api/advertisers").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.HEAD, "/api/publishers, /api/advertisers/").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.GET,
                                "/actuator/health/liveness",
                                "/actuator/health/readiness").permitAll()
                        .requestMatchers(HttpMethod.GET,
                                "/actuator/health",
                                "/actuator/info",
                                "/actuator/metrics",
                                "/actuator/metrics/*").hasRole("ADMIN")
                        .requestMatchers("/actuator", "/actuator/**").denyAll()
                        .anyRequest().authenticated())

                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint(apiEntryPoint)
                        .accessDeniedHandler(apiAccessDeniedHandler))
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class)
                .build();
    }

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    DaoAuthenticationProvider daoAuthenticationProvider(CustomUserDetailsService users,
                                                         PasswordEncoder passwordEncoder) {
        var provider = new DaoAuthenticationProvider(users);
        provider.setPasswordEncoder(passwordEncoder);
        return provider;
    }

    @Bean
    AuthenticationManager authenticationManager(DaoAuthenticationProvider provider) {
        return new ProviderManager(provider);
    }

    @Bean
    AuthenticationEntryPoint apiEntryPoint(ObjectMapper mapper) {
        return (request, response, exception) -> {
            response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
            writeProblem(request, response, mapper, HttpStatus.UNAUTHORIZED, "Authentification requise");
        };
    }

    @Bean
    AccessDeniedHandler apiAccessDeniedHandler(ObjectMapper mapper) {
        return (request, response, exception) ->
                writeProblem(request, response, mapper, HttpStatus.FORBIDDEN, "Accès refusé");
    }

    private void writeProblem(HttpServletRequest request, HttpServletResponse response,
                              ObjectMapper mapper, HttpStatus status, String detail) throws IOException {
        var problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setInstance(URI.create(request.getRequestURI()));
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        mapper.writeValue(response.getOutputStream(), problem);
    }

    private AuthorizationManager<RequestAuthorizationContext> adminOrProfileOwner() {
        return (authentication, context) -> {
            var current = authentication.get();

            boolean admin = current.getAuthorities().stream()
                    .anyMatch(authority -> "ROLE_ADMIN".equals(authority.getAuthority()));

            String requestedId = context.getVariables().get("id");

            boolean owner = current.getPrincipal() instanceof CustomUserDetailsService.ProfileUser user
                    && user.getProfileId().toString().equals(requestedId);

            return new AuthorizationDecision(admin || owner);
        };
    }
}
