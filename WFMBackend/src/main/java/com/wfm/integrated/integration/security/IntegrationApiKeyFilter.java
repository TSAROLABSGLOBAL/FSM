package com.wfm.integrated.integration.security;

import com.wfm.integrated.config.IntegrationProperties;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
public class IntegrationApiKeyFilter extends OncePerRequestFilter {

    private final IntegrationProperties properties;

    public IntegrationApiKeyFilter(IntegrationProperties properties) {
        this.properties = properties;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        if (path == null) {
            return true;
        }
        return !path.startsWith("/ingest")
                && !path.startsWith("/tmf-api/workOrderManagement")
                && !path.startsWith("/tmf-api/appointment")
                && !path.startsWith("/tmf-api/troubleTicket")
                && !path.startsWith("/integration/crm")
                && !path.startsWith("/integration/planner")
                && !path.startsWith("/integration/test-results");
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        String configuredKey = properties.ingest().apiKey();
        if (configuredKey == null || configuredKey.isBlank()) {
            filterChain.doFilter(request, response);
            return;
        }
        String headerName =
                properties.ingest().apiKeyHeader() != null
                        ? properties.ingest().apiKeyHeader()
                        : "X-API-Key";
        String provided = request.getHeader(headerName);
        if (!configuredKey.equals(provided)) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.getWriter().write("{\"detail\":\"Invalid API key\"}");
            return;
        }
        filterChain.doFilter(request, response);
    }
}
