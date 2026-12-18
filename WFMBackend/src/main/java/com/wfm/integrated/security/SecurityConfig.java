package com.wfm.integrated.security;

import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import com.wfm.integrated.integration.security.IntegrationApiKeyFilter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Bean
    SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            IntegrationApiKeyFilter integrationApiKeyFilter,
            JwtAuthenticationFilter jwtFilter)
            throws Exception {
        http.csrf(csrf -> csrf.disable())
                .cors(Customizer.withDefaults())
                .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(
                        auth ->
                                auth.requestMatchers(HttpMethod.OPTIONS, "/**")
                                        .permitAll()
                                        .requestMatchers(
                                                "/health",
                                                "/actuator/health",
                                                "/auth/login",
                                                "/auth/verify",
                                                "/orders",
                                                "/orders/**",
                                                "/ingest/**",
                                                "/tmf-api/workOrderManagement/**",
                                                "/tmf-api/appointment/**",
                                                "/tmf-api/troubleTicket/**",
                                                "/integration/crm/**",
                                                "/integration/planner/**",
                                                "/integration/test-results",
                                                "/integration/test-results/**",
                                                "/integration/sharepoint/**",
                                                "/ws",
                                                "/ws/**",
                                                "/technicians/available",
                                                "/technicians/*/locations",
                                                "/technicians/*/locations/**",
                                                "/scheduler/health",
                                                "/api/v1/scheduling/health",
                                                "/api/v1/notifications/health",
                                                "/api/v1/vision/health",
                                                "/api/v1/tasks/storage/**",
                                                "/api/v1/planning-docs/**",
                                                "/swagger-ui.html",
                                                "/swagger-ui/**",
                                                "/v3/api-docs",
                                                "/v3/api-docs/**")
                                        .permitAll()
                                        .requestMatchers(HttpMethod.POST, "/orders")
                                        .authenticated()
                                        .requestMatchers(
                                                HttpMethod.GET,
                                                "/process-instances",
                                                "/task-instances",
                                                "/territories/**",
                                                "/orders/*/process-instances",
                                                "/process-instances/*/task-instances",
                                                "/technicians",
                                                "/technicians/*/task-instances",
                                                "/bpmn/process-definitions",
                                                "/bpmn/process-definitions/**",
                                                "/bpmn/industry-packs",
                                                "/bpmn/industry-packs/**",
                                                "/process-routing-rules",
                                                "/process-routing-rules/**")
                                        .permitAll()
                                        .requestMatchers(
                                                HttpMethod.POST,
                                                "/bpmn/industry-packs/*/install")
                                        .authenticated()
                                        .requestMatchers(
                                                HttpMethod.POST,
                                                "/process-routing-rules")
                                        .authenticated()
                                        .requestMatchers(
                                                HttpMethod.PUT,
                                                "/process-routing-rules/**")
                                        .authenticated()
                                        .requestMatchers(
                                                HttpMethod.DELETE,
                                                "/process-routing-rules/**")
                                        .authenticated()
                                        .anyRequest()
                                        .authenticated())
                .exceptionHandling(ex -> ex.authenticationEntryPoint(
                        (request, response, authException) ->
                                response.sendError(HttpServletResponse.SC_UNAUTHORIZED, "Unauthorized")))
                .addFilterBefore(jwtFilter, UsernamePasswordAuthenticationFilter.class)
                .addFilterBefore(integrationApiKeyFilter, JwtAuthenticationFilter.class);
        return http.build();
    }
}
