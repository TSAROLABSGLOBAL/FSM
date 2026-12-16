package com.wfm.integrated.integration.tmf621;

import com.wfm.integrated.integration.crm.domain.CrmTroubleTicketLinkDocument;
import com.wfm.integrated.integration.tmf621.dto.Tmf621Dtos.RelatedEntity;
import com.wfm.integrated.integration.tmf621.dto.Tmf621Dtos.RelatedParty;
import com.wfm.integrated.integration.tmf621.dto.Tmf621Dtos.RelatedPlace;
import com.wfm.integrated.integration.tmf621.dto.Tmf621Dtos.TroubleTicket;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

@Component
public class Tmf621TroubleTicketMapper {

    public static final String BASE_HREF = "/tmf-api/troubleTicket/v4/troubleTicket/";
    public static final String WORK_ORDER_HREF = "/tmf-api/workOrderManagement/v4/workOrder/";

    public TroubleTicket toTroubleTicket(CrmTroubleTicketLinkDocument link) {
        List<RelatedParty> parties = new ArrayList<>();
        if (link.getRelatedParty() != null) {
            for (Map<String, Object> row : link.getRelatedParty()) {
                parties.add(
                        new RelatedParty(
                                stringValue(row.get("id")),
                                stringValue(row.get("name")),
                                stringValue(row.get("role"))));
            }
        }

        List<RelatedPlace> places = new ArrayList<>();
        if (link.getRelatedPlace() != null && !link.getRelatedPlace().isEmpty()) {
            Map<String, Object> place = link.getRelatedPlace();
            @SuppressWarnings("unchecked")
            Map<String, Object> geo =
                    place.get("geographicLocation") instanceof Map<?, ?> m
                            ? (Map<String, Object>) m
                            : Map.of();
            places.add(
                    new RelatedPlace(
                            stringValue(place.getOrDefault("role", "AffectedSite")),
                            stringValue(place.get("name")),
                            geo.isEmpty() ? null : geo));
        }

        List<RelatedEntity> entities = new ArrayList<>();
        if (link.getWorkOrderId() != null && !link.getWorkOrderId().isBlank()) {
            entities.add(
                    new RelatedEntity(
                            link.getWorkOrderId(),
                            WORK_ORDER_HREF + link.getWorkOrderId(),
                            "workOrder",
                            "WorkOrder"));
        }
        if (link.getRelatedEntity() != null) {
            for (Map<String, Object> row : link.getRelatedEntity()) {
                String id = stringValue(row.get("id"));
                if (id != null && link.getWorkOrderId() != null && id.equals(link.getWorkOrderId())) {
                    continue;
                }
                entities.add(
                        new RelatedEntity(
                                id,
                                stringValue(row.get("href")),
                                stringValue(row.get("role")),
                                stringValue(row.get("referredType"))));
            }
        }

        return new TroubleTicket(
                link.getTicketId(),
                BASE_HREF + link.getTicketId(),
                link.getExternalId(),
                link.getName(),
                link.getDescription(),
                link.getTicketType(),
                link.getSeverity(),
                link.getPriority(),
                link.getTmfStatus(),
                formatInstant(link.getCreatedAt()),
                formatInstant(link.getLastUpdate()),
                null,
                parties,
                entities,
                places,
                List.of());
    }

    public void applyTicketFields(CrmTroubleTicketLinkDocument link, TroubleTicket ticket) {
        link.setName(ticket.name());
        link.setDescription(ticket.description());
        link.setTicketType(ticket.ticketType());
        link.setSeverity(ticket.severity());
        link.setPriority(ticket.priority());
        if (ticket.status() != null && !ticket.status().isBlank()) {
            link.setTmfStatus(ticket.status());
        }

        if (ticket.relatedParty() != null) {
            List<Map<String, Object>> parties = new ArrayList<>();
            for (RelatedParty party : ticket.relatedParty()) {
                Map<String, Object> row = new LinkedHashMap<>();
                if (party.id() != null) {
                    row.put("id", party.id());
                }
                if (party.name() != null) {
                    row.put("name", party.name());
                }
                row.put("role", party.role() != null ? party.role() : "Customer");
                parties.add(row);
            }
            link.setRelatedParty(parties);
        }

        if (ticket.relatedPlace() != null && !ticket.relatedPlace().isEmpty()) {
            RelatedPlace place = ticket.relatedPlace().get(0);
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("role", place.role() != null ? place.role() : "AffectedSite");
            row.put("name", place.name());
            if (place.geographicLocation() != null) {
                row.put("geographicLocation", place.geographicLocation());
            }
            link.setRelatedPlace(row);
        }

        if (ticket.relatedEntity() != null) {
            List<Map<String, Object>> entities = new ArrayList<>();
            for (RelatedEntity entity : ticket.relatedEntity()) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("id", entity.id());
                row.put("href", entity.href());
                row.put("role", entity.role());
                row.put("referredType", entity.referredType());
                entities.add(row);
            }
            link.setRelatedEntity(entities);
        }
    }

    private static String formatInstant(Instant instant) {
        return instant == null ? null : instant.toString();
    }

    private static String stringValue(Object value) {
        return value == null ? null : String.valueOf(value);
    }
}
