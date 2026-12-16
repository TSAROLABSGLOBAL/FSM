package com.wfm.integrated.integration.crm.web;

import com.wfm.integrated.integration.crm.CrmCallbackClient;
import com.wfm.integrated.integration.crm.repository.CrmAppointmentLinkRepository;
import com.wfm.integrated.integration.tmf646.Tmf646AppointmentService;
import com.wfm.integrated.integration.tmf646.dto.Tmf646Dtos.Appointment;
import com.wfm.integrated.integration.tmf646.dto.Tmf646Dtos.RelatedParty;
import com.wfm.integrated.integration.tmf646.dto.Tmf646Dtos.RelatedPlace;
import com.wfm.integrated.integration.tmf646.dto.Tmf646Dtos.SearchTimeSlot;
import com.wfm.integrated.integration.tmf646.dto.Tmf646Dtos.TimePeriod;
import com.wfm.integrated.integration.tmf646.dto.Tmf646Dtos.TimeSlot;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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
public class CrmAppointmentWebhookController {

    private final Tmf646AppointmentService appointmentService;
    private final CrmCallbackClient callbackClient;
    private final CrmAppointmentLinkRepository linkRepository;

    public CrmAppointmentWebhookController(
            Tmf646AppointmentService appointmentService,
            CrmCallbackClient callbackClient,
            CrmAppointmentLinkRepository linkRepository) {
        this.appointmentService = appointmentService;
        this.callbackClient = callbackClient;
        this.linkRepository = linkRepository;
    }

    @PostMapping("/appointments/search")
    public ResponseEntity<SearchTimeSlot> searchSlots(@RequestBody Map<String, Object> payload) {
        SearchTimeSlot request = toSearchRequest(payload);
        return ResponseEntity.status(HttpStatus.CREATED).body(appointmentService.searchTimeSlot(request));
    }

    @PostMapping("/appointments")
    public ResponseEntity<Map<String, Object>> bookAppointment(
            @RequestBody Map<String, Object> payload,
            @RequestParam(defaultValue = "default") String tenant_id,
            @RequestParam(defaultValue = "true") boolean auto_assign,
            @RequestHeader(value = "X-Correlation-Id", required = false) String correlationId) {
        String eventType = String.valueOf(payload.getOrDefault("eventType", "appointmentBooked"));
        String corr = correlationId != null ? correlationId : stringValue(payload.get("correlationId"));
        String crmOrderId = stringValue(payload.get("crmOrderId"));
        if (crmOrderId == null) {
            crmOrderId = stringValue(payload.get("externalId"));
        }
        if (crmOrderId == null) {
            crmOrderId = stringValue(payload.get("id"));
        }

        callbackClient.recordInboundEvent(eventType, crmOrderId, corr, payload);

        Appointment request = toAppointmentRequest(payload, crmOrderId);
        Appointment created =
                appointmentService.createAppointment(request, auto_assign, tenant_id, corr);

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("crmOrderId", crmOrderId);
        response.put("appointmentId", created.id());
        response.put("externalId", created.externalId());
        response.put("status", created.status());
        response.put("href", created.href());
        if (created.relatedEntity() != null && !created.relatedEntity().isEmpty()) {
            response.put("workOrderId", created.relatedEntity().get(0).id());
        }
        if (created.calendarEvent() != null) {
            response.put("technicianId", created.calendarEvent().id());
        }
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(response);
    }

    @GetMapping("/appointments/{crmOrderId}")
    public Map<String, Object> getAppointmentStatus(@PathVariable String crmOrderId) {
        return linkRepository
                .findByCrmOrderId(crmOrderId)
                .or(() -> linkRepository.findByExternalId(crmOrderId))
                .map(
                        link -> {
                            Appointment appt = appointmentService.getAppointment(link.getAppointmentId());
                            Map<String, Object> row = new LinkedHashMap<>();
                            row.put("crmOrderId", crmOrderId);
                            row.put("appointmentId", appt.id());
                            row.put("externalId", appt.externalId());
                            row.put("status", appt.status());
                            row.put("href", appt.href());
                            row.put("workOrderId", link.getWorkOrderId());
                            row.put("validFor", appt.validFor());
                            row.put("syncStatus", appt.status());
                            return row;
                        })
                .orElseGet(
                        () -> {
                            Map<String, Object> missing = new LinkedHashMap<>();
                            missing.put("crmOrderId", crmOrderId);
                            missing.put("syncStatus", "notFound");
                            return missing;
                        });
    }

    @SuppressWarnings("unchecked")
    private SearchTimeSlot toSearchRequest(Map<String, Object> payload) {
        RelatedPlace place = relatedPlaceFrom(payload);
        TimePeriod period = null;
        if (payload.get("startDateTime") != null && payload.get("endDateTime") != null) {
            period =
                    new TimePeriod(
                            stringValue(payload.get("startDateTime")),
                            stringValue(payload.get("endDateTime")));
        } else if (payload.get("requestedTimeSlot") instanceof List<?> list && !list.isEmpty()) {
            Object first = list.get(0);
            if (first instanceof Map<?, ?> m) {
                Object vf = m.get("validFor");
                if (vf instanceof Map<?, ?> vfm) {
                    period =
                            new TimePeriod(
                                    stringValue(vfm.get("startDateTime")),
                                    stringValue(vfm.get("endDateTime")));
                }
            }
        }
        List<TimeSlot> requested =
                period != null ? List.of(new TimeSlot(null, null, null, period)) : null;
        return new SearchTimeSlot(
                null, null, null, null, null, null, null, place, requested, null);
    }

    private Appointment toAppointmentRequest(Map<String, Object> payload, String crmOrderId) {
        String start = stringValue(payload.get("startDateTime"));
        String end = stringValue(payload.get("endDateTime"));
        if ((start == null || end == null) && payload.get("validFor") instanceof Map<?, ?> vf) {
            start = stringValue(vf.get("startDateTime"));
            end = stringValue(vf.get("endDateTime"));
        }
        RelatedPlace place = relatedPlaceFrom(payload);
        RelatedParty party =
                new RelatedParty(
                        stringValue(payload.getOrDefault("customerId", "CUST-APPT")),
                        null,
                        stringValue(payload.getOrDefault("customerName", "Appointment Customer")),
                        "Customer",
                        "Individual");
        return new Appointment(
                null,
                null,
                stringValue(payload.getOrDefault("category", "orderDeliveryIntervention")),
                null,
                stringValue(payload.getOrDefault("description", "CRM booked installation appointment")),
                crmOrderId,
                null,
                null,
                null,
                List.of(party),
                place,
                null,
                new TimePeriod(start, end));
    }

    private RelatedPlace relatedPlaceFrom(Map<String, Object> payload) {
        Map<String, Object> geo = new LinkedHashMap<>();
        if (payload.get("latitude") != null) {
            geo.put("latitude", payload.get("latitude"));
        }
        if (payload.get("longitude") != null) {
            geo.put("longitude", payload.get("longitude"));
        }
        return new RelatedPlace(
                null,
                null,
                stringValue(payload.getOrDefault("address", "233 S Wacker Dr, Chicago")),
                "AppointmentPlace",
                geo.isEmpty() ? null : geo,
                "Place");
    }

    private static String stringValue(Object value) {
        return value == null ? null : String.valueOf(value);
    }
}
