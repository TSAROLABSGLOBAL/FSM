package com.wfm.integrated.integration.crm;

import com.wfm.integrated.config.CrmIntegrationProperties;
import com.wfm.integrated.integration.crm.repository.CrmIntegrationEventRepository;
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
public class HttpCrmCallbackClient implements CrmCallbackClient {

    private static final Logger log = LoggerFactory.getLogger(HttpCrmCallbackClient.class);
    private static final String WORK_ORDER_HREF_PREFIX = "/tmf-api/workOrderManagement/v4/workOrder/";

    private final CrmIntegrationProperties properties;
    private final CrmIntegrationEventRepository eventRepository;
    private final RestTemplate restTemplate;

    public HttpCrmCallbackClient(
            CrmIntegrationProperties properties,
            CrmIntegrationEventRepository eventRepository) {
        this.properties = properties;
        this.eventRepository = eventRepository;
        this.restTemplate = new RestTemplate();
    }

    @Override
    public void notifyWorkOrderCreated(
            String workOrderId,
            String externalId,
            String crmOrderId,
            String state,
            String correlationId) {
        sendEvent(
                "workOrderCreateEvent",
                workOrderId,
                externalId,
                crmOrderId,
                state,
                correlationId,
                Map.of("vendor", vendorLabel()));
    }

    @Override
    public void notifyWorkOrderStateChange(
            String workOrderId,
            String externalId,
            String crmOrderId,
            String state,
            String correlationId) {
        notifyWorkOrderStateChange(workOrderId, externalId, crmOrderId, state, correlationId, null);
    }

    @Override
    public void notifyWorkOrderStateChange(
            String workOrderId,
            String externalId,
            String crmOrderId,
            String state,
            String correlationId,
            Map<String, Object> extensions) {
        sendEvent(
                "workOrderStateChangeEvent",
                workOrderId,
                externalId,
                crmOrderId,
                state,
                correlationId,
                extensions);
    }

    @Override
    public void recordInboundEvent(
            String eventType, String crmOrderId, String correlationId, Map<String, Object> payload) {
        eventRepository.record("inbound", eventType, crmOrderId, null, correlationId, payload);
    }

    private void sendEvent(
            String eventType,
            String workOrderId,
            String externalId,
            String crmOrderId,
            String state,
            String correlationId,
            Map<String, Object> extensions) {
        Map<String, Object> workOrder = new LinkedHashMap<>();
        workOrder.put("id", workOrderId);
        workOrder.put("href", WORK_ORDER_HREF_PREFIX + workOrderId);
        workOrder.put("externalId", externalId);
        workOrder.put("state", state);
        if (crmOrderId != null) {
            workOrder.put("crmOrderId", crmOrderId);
        }
        if (extensions != null && !extensions.isEmpty()) {
            workOrder.put("extensions", extensions);
        }

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("eventType", eventType);
        body.put("correlationId", correlationId);
        body.put("event", Map.of("workOrder", workOrder));

        eventRepository.record("outbound", eventType, crmOrderId, workOrderId, correlationId, body);

        if (!properties.enabled()) {
            log.debug("CRM callback disabled; skipping {}", eventType);
            return;
        }
        String url = properties.callbackUrl();
        if (url == null || url.isBlank()) {
            log.warn("CRM callback URL not configured; skipping {}", eventType);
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
            log.warn("CRM callback failed for {} order {}: {}", eventType, workOrderId, ex.getMessage());
        }
    }

    private String vendorLabel() {
        String v = properties.vendor();
        return v == null || v.isBlank() ? "generic" : v.trim().toLowerCase();
    }
}
