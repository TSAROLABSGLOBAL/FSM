package com.wfm.integrated.integration.crm;

import com.wfm.integrated.common.exception.BusinessRuleViolationException;
import com.wfm.integrated.integration.tmf621.TicketToTmf697Translator;
import com.wfm.integrated.integration.tmf621.dto.Tmf621Dtos.RelatedParty;
import com.wfm.integrated.integration.tmf621.dto.Tmf621Dtos.RelatedPlace;
import com.wfm.integrated.integration.tmf621.dto.Tmf621Dtos.TroubleTicket;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;

@Component
public class CrmToTmf621Translator {

    private static final Set<String> SUPPORTED =
            Set.of(
                    TicketToTmf697Translator.BROADBAND_OUTAGE,
                    TicketToTmf697Translator.ONT_CPE_FAILURE,
                    TicketToTmf697Translator.LINE_FIBER_FAULT);

    public TroubleTicket translate(Map<String, Object> crmTicket) {
        String crmTicketId = stringValue(crmTicket.get("crmTicketId"));
        if (crmTicketId == null || crmTicketId.isBlank()) {
            crmTicketId = stringValue(crmTicket.get("id"));
        }
        if (crmTicketId == null || crmTicketId.isBlank()) {
            throw new BusinessRuleViolationException("crmTicketId is required");
        }

        String ticketType = stringValue(crmTicket.get("ticketType"));
        if (ticketType == null || ticketType.isBlank()) {
            ticketType = TicketToTmf697Translator.BROADBAND_OUTAGE;
        }
        if (!SUPPORTED.contains(ticketType)) {
            throw new BusinessRuleViolationException(
                    "Unsupported ticketType: " + ticketType + "; expected one of " + SUPPORTED);
        }

        String customerName = stringValue(crmTicket.get("customerName"));
        String customerId = stringValue(crmTicket.get("customerId"));
        String address = stringValue(crmTicket.get("address"));
        Double lat = doubleValue(crmTicket.get("latitude"));
        Double lng = doubleValue(crmTicket.get("longitude"));
        Map<String, Object> geo =
                Map.of(
                        "latitude", lat != null ? lat : 41.878876,
                        "longitude", lng != null ? lng : -87.635915);

        String name = stringValue(crmTicket.get("name"));
        if (name == null || name.isBlank()) {
            name = ticketType + " ticket " + crmTicketId;
        }
        String description = stringValue(crmTicket.get("description"));
        if (description == null || description.isBlank()) {
            description = defaultDescription(ticketType, crmTicketId);
        }

        return new TroubleTicket(
                null,
                null,
                crmTicketId,
                name,
                description,
                ticketType,
                stringValue(crmTicket.getOrDefault("severity", "Major")),
                stringValue(crmTicket.getOrDefault("priority", "High")),
                null,
                null,
                null,
                stringValue(crmTicket.get("expectedResolutionDate")),
                List.of(new RelatedParty(customerId, customerName, "Customer")),
                List.of(),
                List.of(
                        new RelatedPlace(
                                "AffectedSite",
                                address != null ? address : "233 S Wacker Dr, Chicago",
                                geo)),
                List.of());
    }

    private static String defaultDescription(String ticketType, String crmTicketId) {
        return switch (ticketType) {
            case TicketToTmf697Translator.ONT_CPE_FAILURE ->
                    "ONT/CPE equipment failure reported for CRM ticket " + crmTicketId;
            case TicketToTmf697Translator.LINE_FIBER_FAULT ->
                    "Line/fiber plant fault reported for CRM ticket " + crmTicketId;
            default -> "Broadband service outage reported for CRM ticket " + crmTicketId;
        };
    }

    private static String stringValue(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private static Double doubleValue(Object value) {
        if (value instanceof Number number) {
            return number.doubleValue();
        }
        if (value == null) {
            return null;
        }
        try {
            return Double.parseDouble(String.valueOf(value));
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}
