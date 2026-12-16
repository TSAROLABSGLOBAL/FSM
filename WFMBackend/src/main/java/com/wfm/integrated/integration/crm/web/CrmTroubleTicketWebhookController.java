package com.wfm.integrated.integration.crm.web;

import com.wfm.integrated.integration.crm.CrmCallbackClient;
import com.wfm.integrated.integration.crm.CrmToTmf621Translator;
import com.wfm.integrated.integration.crm.CrmTroubleTicketStatusService;
import com.wfm.integrated.integration.crm.repository.CrmIntegrationEventRepository;
import com.wfm.integrated.integration.tmf621.Tmf621TroubleTicketService;
import com.wfm.integrated.integration.tmf621.dto.Tmf621Dtos.TroubleTicket;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/integration/crm")
public class CrmTroubleTicketWebhookController {

    private final CrmToTmf621Translator translator;
    private final Tmf621TroubleTicketService troubleTicketService;
    private final CrmCallbackClient callbackClient;
    private final CrmIntegrationEventRepository eventRepository;
    private final CrmTroubleTicketStatusService ticketStatusService;

    public CrmTroubleTicketWebhookController(
            CrmToTmf621Translator translator,
            Tmf621TroubleTicketService troubleTicketService,
            CrmCallbackClient callbackClient,
            CrmIntegrationEventRepository eventRepository,
            CrmTroubleTicketStatusService ticketStatusService) {
        this.translator = translator;
        this.troubleTicketService = troubleTicketService;
        this.callbackClient = callbackClient;
        this.eventRepository = eventRepository;
        this.ticketStatusService = ticketStatusService;
    }

    @PostMapping("/troubleTickets")
    public ResponseEntity<Map<String, Object>> onTroubleTicketCreated(
            @RequestBody Map<String, Object> payload,
            @RequestParam(defaultValue = "default") String tenant_id,
            @RequestParam(defaultValue = "true") boolean auto_assign,
            @RequestHeader(value = "X-Correlation-Id", required = false) String correlationId) {
        String eventType = String.valueOf(payload.getOrDefault("eventType", "troubleTicketCreated"));
        String corr = correlationId != null ? correlationId : stringValue(payload.get("correlationId"));
        String crmTicketId = stringValue(payload.get("crmTicketId"));
        if (crmTicketId == null) {
            crmTicketId = stringValue(payload.get("id"));
        }

        callbackClient.recordInboundEvent(eventType, crmTicketId, corr, payload);

        TroubleTicket tmfRequest = translator.translate(payload);
        TroubleTicket created =
                troubleTicketService.createFromCrm(crmTicketId, tmfRequest, tenant_id, auto_assign, corr);

        String workOrderId =
                created.relatedEntity() == null
                        ? null
                        : created.relatedEntity().stream()
                                .filter(e -> "workOrder".equalsIgnoreCase(e.role()))
                                .map(e -> e.id())
                                .findFirst()
                                .orElse(null);

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("crmTicketId", crmTicketId);
        response.put("troubleTicketId", created.id());
        response.put("workOrderId", workOrderId);
        response.put("externalId", created.externalId());
        response.put("status", created.status());
        response.put("ticketType", created.ticketType());
        response.put("href", created.href());
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(response);
    }

    @GetMapping("/troubleTickets/{crmTicketId}")
    public Map<String, Object> getTicketStatus(@PathVariable String crmTicketId) {
        return ticketStatusService.getTicketStatus(crmTicketId);
    }

    @GetMapping("/troubleTicketEvents")
    public List<Map<String, Object>> listEvents(@RequestParam(required = false) String crmTicketId) {
        return eventRepository.findByCrmOrderId(crmTicketId).stream()
                .map(
                        event -> {
                            Map<String, Object> row = new LinkedHashMap<>();
                            row.put("id", event.getId());
                            row.put("direction", event.getDirection());
                            row.put("eventType", event.getEventType());
                            row.put("crmTicketId", event.getCrmOrderId());
                            row.put("workOrderId", event.getWorkOrderId());
                            row.put("correlationId", event.getCorrelationId());
                            row.put("payload", event.getPayload());
                            row.put("createdAt", event.getCreatedAt());
                            return row;
                        })
                .collect(Collectors.toList());
    }

    private static String stringValue(Object value) {
        return value == null ? null : String.valueOf(value);
    }
}
