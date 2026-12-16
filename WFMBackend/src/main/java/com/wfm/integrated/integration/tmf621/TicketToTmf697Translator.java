package com.wfm.integrated.integration.tmf621;

import com.wfm.integrated.common.exception.BusinessRuleViolationException;
import com.wfm.integrated.integration.tmf621.dto.Tmf621Dtos.RelatedParty;
import com.wfm.integrated.integration.tmf621.dto.Tmf621Dtos.RelatedPlace;
import com.wfm.integrated.integration.tmf621.dto.Tmf621Dtos.TroubleTicket;
import com.wfm.integrated.integration.tmf697.dto.Tmf697Dtos.Place;
import com.wfm.integrated.integration.tmf697.dto.Tmf697Dtos.Work;
import com.wfm.integrated.integration.tmf697.dto.Tmf697Dtos.WorkOrder;
import com.wfm.integrated.integration.tmf697.dto.Tmf697Dtos.WorkOrderItem;
import com.wfm.integrated.integration.tmf697.dto.Tmf697Dtos.WorkSpecification;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * Translates a TMF621 trouble ticket into a TMF697 work order for FSM field dispatch.
 */
@Component
public class TicketToTmf697Translator {

    public static final String BROADBAND_OUTAGE = "BroadbandOutage";
    public static final String ONT_CPE_FAILURE = "OntCpeFailure";
    public static final String LINE_FIBER_FAULT = "LineFiberFault";

    private static final Set<String> SUPPORTED =
            Set.of(BROADBAND_OUTAGE, ONT_CPE_FAILURE, LINE_FIBER_FAULT);

    public WorkOrder translate(TroubleTicket ticket) {
        if (ticket == null) {
            throw new BusinessRuleViolationException("Trouble ticket is required");
        }
        String ticketType = ticket.ticketType();
        if (ticketType == null || ticketType.isBlank()) {
            throw new BusinessRuleViolationException("ticketType is required");
        }
        if (!SUPPORTED.contains(ticketType)) {
            throw new BusinessRuleViolationException(
                    "Unsupported ticketType: " + ticketType + "; expected one of " + SUPPORTED);
        }

        String externalId =
                ticket.externalId() != null && !ticket.externalId().isBlank()
                        ? ticket.externalId()
                        : ticket.id();
        if (externalId == null || externalId.isBlank()) {
            throw new BusinessRuleViolationException("externalId or id is required");
        }

        String address = "233 S Wacker Dr, Chicago";
        Double lat = 41.878876;
        Double lng = -87.635915;
        if (ticket.relatedPlace() != null && !ticket.relatedPlace().isEmpty()) {
            RelatedPlace place = ticket.relatedPlace().get(0);
            if (place.name() != null && !place.name().isBlank()) {
                address = place.name();
            }
            if (place.geographicLocation() != null) {
                Object la = place.geographicLocation().get("latitude");
                Object lo = place.geographicLocation().get("longitude");
                if (la instanceof Number n) {
                    lat = n.doubleValue();
                }
                if (lo instanceof Number n) {
                    lng = n.doubleValue();
                }
            }
        }

        String customerId = null;
        String customerName = null;
        if (ticket.relatedParty() != null) {
            for (RelatedParty party : ticket.relatedParty()) {
                if (party == null) {
                    continue;
                }
                if (customerName == null) {
                    customerId = party.id();
                    customerName = party.name();
                }
                if ("Customer".equalsIgnoreCase(party.role())) {
                    customerId = party.id();
                    customerName = party.name();
                    break;
                }
            }
        }

        WorkSpec spec = workSpecFor(ticketType);
        Map<String, Object> geo = Map.of("latitude", lat, "longitude", lng);

        Work work =
                new Work(
                        spec.workDescription(),
                        new WorkSpecification(spec.specId(), ticketType),
                        List.of(new Place("AffectedSite", address, geo)),
                        List.of(
                                new com.wfm.integrated.integration.tmf697.dto.Tmf697Dtos.RelatedParty(
                                        customerId, customerName, "Customer")));

        WorkOrderItem item =
                new WorkOrderItem("1", spec.itemDescription(), "add", null, work);

        String description =
                ticket.description() != null && !ticket.description().isBlank()
                        ? ticket.description()
                        : spec.defaultOrderDescription() + " for ticket " + externalId;

        return new WorkOrder(
                null,
                null,
                description,
                externalId,
                mapPriority(ticket.priority()),
                null,
                ticket.expectedResolutionDate(),
                List.of(item),
                List.of(
                        new com.wfm.integrated.integration.tmf697.dto.Tmf697Dtos.RelatedParty(
                                customerId, customerName, "Customer")));
    }

    private static String mapPriority(String priority) {
        if (priority == null || priority.isBlank()) {
            return "2";
        }
        return switch (priority.toLowerCase()) {
            case "critical" -> "1";
            case "high" -> "2";
            case "medium" -> "3";
            case "low" -> "4";
            default -> priority;
        };
    }

    private static WorkSpec workSpecFor(String ticketType) {
        return switch (ticketType) {
            case BROADBAND_OUTAGE ->
                    new WorkSpec(
                            "tt-bb-outage-001",
                            "Diagnose and restore broadband service outage",
                            "Broadband outage repair work item",
                            "Field repair for broadband outage");
            case ONT_CPE_FAILURE ->
                    new WorkSpec(
                            "tt-ont-cpe-001",
                            "Replace or repair failed ONT/CPE equipment",
                            "ONT/CPE failure repair work item",
                            "Field repair for ONT/CPE failure");
            case LINE_FIBER_FAULT ->
                    new WorkSpec(
                            "tt-line-fiber-001",
                            "Locate and repair line or fiber plant fault",
                            "Line/fiber fault repair work item",
                            "Field repair for line/fiber fault");
            default -> throw new BusinessRuleViolationException("Unsupported ticketType: " + ticketType);
        };
    }

    private record WorkSpec(
            String specId, String workDescription, String itemDescription, String defaultOrderDescription) {}
}
