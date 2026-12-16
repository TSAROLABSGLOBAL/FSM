package com.wfm.integrated.integration.crm;

import com.wfm.integrated.config.CrmIntegrationProperties;
import com.wfm.integrated.integration.crm.repository.CrmIntegrationEventRepository;
import com.wfm.integrated.integration.tmf646.dto.Tmf646Dtos.Appointment;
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
public class HttpCrmAppointmentCallbackClient implements CrmAppointmentCallbackClient {

    private static final Logger log = LoggerFactory.getLogger(HttpCrmAppointmentCallbackClient.class);

    private final CrmIntegrationProperties properties;
    private final CrmIntegrationEventRepository eventRepository;
    private final RestTemplate restTemplate;

    public HttpCrmAppointmentCallbackClient(
            CrmIntegrationProperties properties, CrmIntegrationEventRepository eventRepository) {
        this.properties = properties;
        this.eventRepository = eventRepository;
        this.restTemplate = new RestTemplate();
    }

    @Override
    public void notifyAppointmentCreated(Appointment appointment, String correlationId) {
        send("appointmentCreateEvent", appointment, correlationId);
    }

    @Override
    public void notifyAppointmentStateChange(Appointment appointment, String correlationId) {
        send("appointmentStateChangeEvent", appointment, correlationId);
    }

    private void send(String eventType, Appointment appointment, String correlationId) {
        Map<String, Object> appt = new LinkedHashMap<>();
        appt.put("id", appointment.id());
        appt.put("href", appointment.href());
        appt.put("externalId", appointment.externalId());
        appt.put("status", appointment.status());
        if (appointment.validFor() != null) {
            appt.put(
                    "validFor",
                    Map.of(
                            "startDateTime",
                            appointment.validFor().startDateTime(),
                            "endDateTime",
                            appointment.validFor().endDateTime()));
        }
        if (appointment.relatedEntity() != null && !appointment.relatedEntity().isEmpty()) {
            appt.put(
                    "workOrderId",
                    appointment.relatedEntity().stream()
                            .filter(e -> "workOrder".equalsIgnoreCase(e.role())
                                    || "WorkOrder".equalsIgnoreCase(e.referredType()))
                            .map(e -> e.id())
                            .findFirst()
                            .orElse(null));
        }

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("eventType", eventType);
        body.put("correlationId", correlationId);
        body.put("event", Map.of("appointment", appt));

        String crmOrderId = appointment.externalId();
        eventRepository.record(
                "outbound", eventType, crmOrderId, String.valueOf(appt.get("workOrderId")), correlationId, body);

        if (!properties.enabled()) {
            log.debug("CRM callback disabled; skipping {}", eventType);
            return;
        }
        String url = properties.appointmentCallbackUrl();
        if (url == null || url.isBlank()) {
            url = properties.callbackUrl();
        }
        if (url == null || url.isBlank()) {
            log.warn("CRM appointment callback URL not configured; skipping {}", eventType);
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
            log.warn("CRM appointment callback failed for {}: {}", eventType, ex.getMessage());
        }
    }
}
