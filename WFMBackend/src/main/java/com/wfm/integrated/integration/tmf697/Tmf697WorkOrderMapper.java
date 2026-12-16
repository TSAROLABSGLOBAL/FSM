package com.wfm.integrated.integration.tmf697;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wfm.integrated.integration.tmf697.dto.Tmf697Dtos.Place;
import com.wfm.integrated.integration.tmf697.dto.Tmf697Dtos.RelatedParty;
import com.wfm.integrated.integration.tmf697.dto.Tmf697Dtos.Work;
import com.wfm.integrated.integration.tmf697.dto.Tmf697Dtos.WorkOrder;
import com.wfm.integrated.integration.tmf697.dto.Tmf697Dtos.WorkOrderItem;
import com.wfm.integrated.integration.tmf697.dto.Tmf697Dtos.WorkSpecification;
import com.wfm.integrated.order.domain.OrderDocument;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

@Component
public class Tmf697WorkOrderMapper {

    private static final String BASE_HREF = "/tmf-api/workOrderManagement/v4/workOrder/";

    private final ObjectMapper objectMapper;

    public Tmf697WorkOrderMapper(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public String toCanonicalJson(WorkOrder request) {
        try {
            return objectMapper.writeValueAsString(toCanonicalMap(request));
        } catch (JsonProcessingException ex) {
            throw new IllegalArgumentException("Unable to serialize TMF697 work order", ex);
        }
    }

    public Map<String, Object> toCanonicalMap(WorkOrder request) {
        Map<String, Object> canonical = new LinkedHashMap<>();
        canonical.put("externalId", request.externalId());
        canonical.put("description", request.description());
        canonical.put("priority", request.priority() != null ? request.priority() : "medium");
        canonical.put("requestedCompletionDate", request.requestedCompletionDate());

        String category = resolveCategory(request);
        canonical.put("category", category);
        canonical.put("serviceOrderItem", toServiceOrderItems(request, category));
        canonical.put("relatedParty", toRelatedPartyMaps(request));

        Map<String, Object> location = extractLocation(request);
        if (!location.isEmpty()) {
            canonical.put("location", location);
        }
        return canonical;
    }

    public WorkOrder toWorkOrder(OrderDocument order) {
        return new WorkOrder(
                order.getId(),
                BASE_HREF + order.getId(),
                order.getDescription(),
                order.getExternalId(),
                order.getPriority(),
                Tmf697StateMapper.toTmfState(order.getStatus()),
                null,
                List.of(),
                List.of());
    }

    private static String resolveCategory(WorkOrder request) {
        if (request.workOrderItem() == null || request.workOrderItem().isEmpty()) {
            return "BroadbandInstallation";
        }
        WorkOrderItem first = request.workOrderItem().get(0);
        if (first.work() != null
                && first.work().workSpecification() != null
                && first.work().workSpecification().name() != null
                && !first.work().workSpecification().name().isBlank()) {
            return first.work().workSpecification().name();
        }
        return "BroadbandInstallation";
    }

    private static List<Map<String, Object>> toServiceOrderItems(WorkOrder request, String category) {
        List<Map<String, Object>> items = new ArrayList<>();
        if (request.workOrderItem() == null || request.workOrderItem().isEmpty()) {
            items.add(serviceItem("1", "Broadband", "Install", "ont"));
            items.add(serviceItem("2", "Broadband", "Activate", "fiber"));
            return items;
        }
        if ("BroadbandInstallation".equalsIgnoreCase(category) && request.workOrderItem().size() == 1) {
            items.add(serviceItem("1", "Broadband", "Install", "ont"));
            items.add(serviceItem("2", "Broadband", "Activate", "fiber"));
            return items;
        }
        if ("OntCpeFailure".equalsIgnoreCase(category)
                || "EquipmentFault".equalsIgnoreCase(category)) {
            items.add(serviceItem("1", category, "Fault", "replacement"));
            return items;
        }
        int idx = 1;
        for (WorkOrderItem item : request.workOrderItem()) {
            Work work = item.work();
            String specName =
                    work != null && work.workSpecification() != null
                            ? work.workSpecification().name()
                            : category;
            String[] parts = specName != null ? specName.split("-") : new String[] {category, "Task"};
            String serviceCategory = parts.length > 0 ? parts[0] : "Broadband";
            String serviceType = parts.length > 1 ? parts[1] : "Install";
            items.add(serviceItem(String.valueOf(idx++), serviceCategory, serviceType, "field"));
        }
        return items;
    }

    private static Map<String, Object> serviceItem(
            String id, String category, String serviceType, String subtype) {
        Map<String, Object> service = new LinkedHashMap<>();
        service.put("category", category);
        service.put("serviceType", serviceType);
        service.put("serviceSubtype", subtype);
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("id", id);
        item.put("action", "add");
        item.put("service", service);
        return item;
    }

    private static List<Map<String, Object>> toRelatedPartyMaps(WorkOrder request) {
        List<Map<String, Object>> parties = new ArrayList<>();
        if (request.relatedParty() != null) {
            for (RelatedParty party : request.relatedParty()) {
                parties.add(relatedPartyMap(party));
            }
        }
        if (request.workOrderItem() != null) {
            for (WorkOrderItem item : request.workOrderItem()) {
                if (item.work() != null && item.work().relatedParty() != null) {
                    for (RelatedParty party : item.work().relatedParty()) {
                        parties.add(relatedPartyMap(party));
                    }
                }
            }
        }
        return parties;
    }

    private static Map<String, Object> relatedPartyMap(RelatedParty party) {
        Map<String, Object> map = new LinkedHashMap<>();
        if (party.id() != null) {
            map.put("id", party.id());
        }
        if (party.name() != null) {
            map.put("name", party.name());
        }
        map.put("role", party.role() != null ? party.role() : "Customer");
        return map;
    }

    private static Map<String, Object> extractLocation(WorkOrder request) {
        Map<String, Object> location = new HashMap<>();
        if (request.workOrderItem() == null) {
            return location;
        }
        for (WorkOrderItem item : request.workOrderItem()) {
            if (item.work() == null || item.work().place() == null) {
                continue;
            }
            for (Place place : item.work().place()) {
                if (place.geographicLocation() != null && !place.geographicLocation().isEmpty()) {
                    Object lat = place.geographicLocation().get("latitude");
                    Object lng = place.geographicLocation().get("longitude");
                    if (lat != null) {
                        location.put("lat", lat);
                    }
                    if (lng != null) {
                        location.put("lng", lng);
                    }
                }
                if (place.name() != null) {
                    location.put("address", place.name());
                }
                if (!location.isEmpty()) {
                    return location;
                }
            }
        }
        return location;
    }
}
