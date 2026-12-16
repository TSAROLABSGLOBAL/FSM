package com.wfm.integrated.integration.crm;

import com.wfm.integrated.common.exception.ResourceNotFoundException;
import com.wfm.integrated.integration.crm.domain.CrmIntegrationEventDocument;
import com.wfm.integrated.integration.crm.domain.CrmTroubleTicketLinkDocument;
import com.wfm.integrated.integration.crm.repository.CrmIntegrationEventRepository;
import com.wfm.integrated.integration.crm.repository.CrmTroubleTicketLinkRepository;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Service;

/**
 * Read model for CRM trouble-ticket sync status. Used by {@code GET
 * /integration/crm/troubleTickets/{id}} and proxied through WireMock in local POC.
 */
@Service
public class CrmTroubleTicketStatusService {

    private final CrmTroubleTicketLinkRepository linkRepository;
    private final CrmIntegrationEventRepository eventRepository;

    public CrmTroubleTicketStatusService(
            CrmTroubleTicketLinkRepository linkRepository, CrmIntegrationEventRepository eventRepository) {
        this.linkRepository = linkRepository;
        this.eventRepository = eventRepository;
    }

    public Map<String, Object> getTicketStatus(String crmTicketId) {
        Optional<CrmTroubleTicketLinkDocument> link = linkRepository.findByCrmTicketId(crmTicketId);
        List<CrmIntegrationEventDocument> events = eventRepository.findByCrmOrderId(crmTicketId);

        if (link.isEmpty() && events.isEmpty()) {
            throw new ResourceNotFoundException("CRM trouble ticket not found: " + crmTicketId);
        }

        String fsmWorkOrderId = link.map(CrmTroubleTicketLinkDocument::getWorkOrderId).orElse(null);
        String troubleTicketId = link.map(CrmTroubleTicketLinkDocument::getTicketId).orElse(null);
        String syncStatus = deriveSyncStatus(link, events);
        Instant lastSyncAt = events.isEmpty() ? null : events.get(0).getCreatedAt();
        String lastEventType = events.isEmpty() ? null : events.get(0).getEventType();

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("crmTicketId", crmTicketId);
        response.put("status", link.isPresent() || hasOutboundEvent(events) ? "linked" : "created");
        response.put("syncStatus", syncStatus);
        response.put("fsmTroubleTicketId", troubleTicketId);
        response.put("fsmWorkOrderId", fsmWorkOrderId);
        response.put("ticketType", link.map(CrmTroubleTicketLinkDocument::getTicketType).orElse(null));
        response.put("lastEventType", lastEventType);
        response.put("lastSyncAt", lastSyncAt);
        response.put(
                "callbackContract",
                "Real CRM: implement POST receiver at CRM_TROUBLE_TICKET_CALLBACK_URL with"
                        + " troubleTicketCreateEvent / troubleTicketStateChangeEvent and"
                        + " CRM_CALLBACK_URL with workOrderCreateEvent / workOrderStateChangeEvent");
        return response;
    }

    private static boolean hasOutboundEvent(List<CrmIntegrationEventDocument> events) {
        return events.stream().anyMatch(e -> "outbound".equals(e.getDirection()));
    }

    private static String deriveSyncStatus(
            Optional<CrmTroubleTicketLinkDocument> link, List<CrmIntegrationEventDocument> events) {
        if (link.isPresent() && link.get().getTmfStatus() != null) {
            return link.get().getTmfStatus();
        }
        for (CrmIntegrationEventDocument event : events) {
            if (!"outbound".equals(event.getDirection())) {
                continue;
            }
            String status = extractTicketStatus(event);
            if (status != null && !status.isBlank()) {
                return status;
            }
            if ("troubleTicketCreateEvent".equals(event.getEventType())) {
                return "acknowledged";
            }
            if ("workOrderCreateEvent".equals(event.getEventType())) {
                return "acknowledged";
            }
        }
        return "created";
    }

    @SuppressWarnings("unchecked")
    private static String extractTicketStatus(CrmIntegrationEventDocument event) {
        Map<String, Object> payload = event.getPayload();
        if (payload == null) {
            return null;
        }
        Object eventObj = payload.get("event");
        if (!(eventObj instanceof Map<?, ?> eventMap)) {
            return null;
        }
        Object ticketObj = ((Map<String, Object>) eventMap).get("troubleTicket");
        if (ticketObj instanceof Map<?, ?> ticketMap) {
            Object status = ((Map<String, Object>) ticketMap).get("status");
            return status != null ? String.valueOf(status) : null;
        }
        Object workOrderObj = ((Map<String, Object>) eventMap).get("workOrder");
        if (workOrderObj instanceof Map<?, ?> workOrderMap) {
            Object state = ((Map<String, Object>) workOrderMap).get("state");
            return state != null ? String.valueOf(state) : null;
        }
        return null;
    }
}
