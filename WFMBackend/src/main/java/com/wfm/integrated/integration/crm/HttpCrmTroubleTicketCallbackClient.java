package com.wfm.integrated.integration.crm;

import com.wfm.integrated.config.CrmIntegrationProperties;
import com.wfm.integrated.integration.crm.repository.CrmIntegrationEventRepository;
import com.wfm.integrated.integration.tmf621.dto.Tmf621Dtos.TroubleTicket;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;

@Component
public class HttpCrmTroubleTicketCallbackClient implements CrmTroubleTicketCallbackClient {

    private static final Logger log = LoggerFactory.getLogger(HttpCrmTroubleTicketCallbackClient.class);

    private final CrmIntegrationProperties properties;
    private final CrmIntegrationEventRepository eventRepository;
    private final RestTemplate restTemplate;

    public HttpCrmTroubleTicketCallbackClient(
            CrmIntegrationProperties properties, CrmIntegrationEventRepository eventRepository) {
        this.properties = properties;
        this.eventRepository = eventRepository;
        this.restTemplate = new RestTemplate();
    }

    @Override
    public void notifyTroubleTicketCreated(TroubleTicket ticket, String correlationId) {
        send("troubleTicketCreateEvent", ticket, correlationId);
    }

    @Override
    public void notifyTroubleTicketStateChange(TroubleTicket ticket, String correlationId) {
        send("troubleTicketStateChangeEvent", ticket, correlationId);
    }

    private void send(String eventType, TroubleTicket ticket, String correlationId) {
        Map<String, Object> tt = new LinkedHashMap<>();
        tt.put("id", ticket.id());
        tt.put("href", ticket.href());
        tt.put("externalId", ticket.externalId());
        tt.put("status", ticket.status());
        tt.put("ticketType", ticket.ticketType());
        tt.put("severity", ticket.severity());
        tt.put("priority", ticket.priority());
        if (ticket.relatedEntity() != null && !ticket.relatedEntity().isEmpty()) {
            tt.put(
                    "workOrderId",
                    ticket.relatedEntity().stream()
                            .filter(
                                    e ->
                                            "workOrder".equalsIgnoreCase(e.role())
                                                    || "WorkOrder".equalsIgnoreCase(e.referredType()))
                            .map(e -> e.id())
                            .findFirst()
                            .orElse(null));
        }

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("eventType", eventType);
        body.put("correlationId", correlationId);
        body.put("event", Map.of("troubleTicket", tt));

        String crmTicketId = ticket.externalId();
        String workOrderId =
                tt.get("workOrderId") != null ? String.valueOf(tt.get("workOrderId")) : null;
        eventRepository.record("outbound", eventType, crmTicketId, workOrderId, correlationId, body);

        if (!properties.enabled()) {
            log.debug("CRM callback disabled; skipping {}", eventType);
            return;
        }
        String url = properties.troubleTicketCallbackUrl();
        if (url == null || url.isBlank()) {
            url = properties.callbackUrl();
        }
        if (url == null || url.isBlank()) {
            log.warn("CRM trouble ticket callback URL not configured; skipping {}", eventType);
            return;
        }
        try {
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            if (correlationId != null && !correlationId.isBlank()) {
                headers.set("X-Correlation-Id", correlationId);
            }
            if (properties.callbackApiKey() != null && !properties.callbackApiKey().isBlank()) {
                headers.set("X-API-Key", properties.callbackApiKey());
            }
            restTemplate.postForEntity(url, new HttpEntity<>(body, headers), Void.class);
        } catch (RestClientException ex) {
            log.warn("CRM trouble ticket callback failed for {}: {}", eventType, ex.getMessage());
        }
    }
}
