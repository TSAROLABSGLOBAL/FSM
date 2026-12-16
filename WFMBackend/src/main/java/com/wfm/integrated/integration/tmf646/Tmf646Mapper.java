package com.wfm.integrated.integration.tmf646;

import com.wfm.integrated.integration.crm.domain.CrmAppointmentLinkDocument;
import com.wfm.integrated.integration.tmf646.dto.Tmf646Dtos.Appointment;
import com.wfm.integrated.integration.tmf646.dto.Tmf646Dtos.CalendarEventRef;
import com.wfm.integrated.integration.tmf646.dto.Tmf646Dtos.RelatedEntity;
import com.wfm.integrated.integration.tmf646.dto.Tmf646Dtos.RelatedParty;
import com.wfm.integrated.integration.tmf646.dto.Tmf646Dtos.RelatedPlace;
import com.wfm.integrated.integration.tmf646.dto.Tmf646Dtos.TimePeriod;
import com.wfm.integrated.scheduling.domain.AppointmentDocument;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class Tmf646Mapper {

    public static final String APPOINTMENT_HREF_PREFIX = "/tmf-api/appointment/v4/appointment/";
    public static final String SEARCH_HREF_PREFIX = "/tmf-api/appointment/v4/searchTimeSlot/";

    private Tmf646Mapper() {}

    public static String toTmfStatus(String internalState) {
        if (internalState == null) {
            return "initialized";
        }
        return switch (internalState.toUpperCase()) {
            case "SCHEDULED" -> "confirmed";
            case "CANCELLED" -> "cancelled";
            case "COMPLETED" -> "completed";
            case "FAILED" -> "failed";
            default -> "initialized";
        };
    }

    public static String toInternalState(String tmfStatus) {
        if (tmfStatus == null) {
            return "PENDING";
        }
        return switch (tmfStatus) {
            case "confirmed" -> "SCHEDULED";
            case "cancelled" -> "CANCELLED";
            case "completed" -> "COMPLETED";
            case "failed" -> "FAILED";
            default -> "PENDING";
        };
    }

    public static Appointment toAppointment(AppointmentDocument doc, CrmAppointmentLinkDocument link) {
        Map<String, Object> window = doc.getWindow() != null ? doc.getWindow() : Map.of();
        TimePeriod validFor =
                new TimePeriod(stringVal(window.get("start")), stringVal(window.get("end")));

        String status = link != null && link.getTmfStatus() != null
                ? link.getTmfStatus()
                : toTmfStatus(doc.getState());

        CalendarEventRef calendarEvent = null;
        if (doc.getAssignedTechnicianId() != null && !doc.getAssignedTechnicianId().isBlank()) {
            calendarEvent =
                    new CalendarEventRef(
                            doc.getAssignedTechnicianId(),
                            "/api/v1/technicians/" + doc.getAssignedTechnicianId(),
                            "technician-calendar",
                            "CalendarEvent");
        }

        List<RelatedEntity> relatedEntities = new ArrayList<>();
        if (link != null && link.getWorkOrderId() != null) {
            relatedEntities.add(
                    new RelatedEntity(
                            link.getWorkOrderId(),
                            "/tmf-api/workOrderManagement/v4/workOrder/" + link.getWorkOrderId(),
                            "Field work order",
                            "workOrder",
                            "WorkOrder"));
        }
        if (link != null && link.getRelatedEntity() != null) {
            for (Map<String, Object> row : link.getRelatedEntity()) {
                relatedEntities.add(mapRelatedEntity(row));
            }
        }

        List<RelatedParty> relatedParties = new ArrayList<>();
        if (doc.getAssignedTechnicianId() != null) {
            relatedParties.add(
                    new RelatedParty(
                            doc.getAssignedTechnicianId(),
                            null,
                            "Assigned technician",
                            "technician",
                            "Individual"));
        }
        if (link != null && link.getRelatedParty() != null) {
            for (Map<String, Object> row : link.getRelatedParty()) {
                relatedParties.add(mapRelatedParty(row));
            }
        }

        RelatedPlace place = null;
        if (link != null && link.getRelatedPlace() != null && !link.getRelatedPlace().isEmpty()) {
            place = mapRelatedPlace(link.getRelatedPlace());
        } else if (doc.getServiceLocation() != null && !doc.getServiceLocation().isEmpty()) {
            Map<String, Object> loc = doc.getServiceLocation();
            Map<String, Object> geo = new LinkedHashMap<>();
            if (loc.get("lat") != null) {
                geo.put("latitude", loc.get("lat"));
            }
            if (loc.get("lon") != null) {
                geo.put("longitude", loc.get("lon"));
            } else if (loc.get("lng") != null) {
                geo.put("longitude", loc.get("lng"));
            }
            place =
                    new RelatedPlace(
                            null,
                            null,
                            stringVal(loc.get("address")),
                            "AppointmentPlace",
                            geo.isEmpty() ? null : geo,
                            "Place");
        }

        return new Appointment(
                doc.getId(),
                APPOINTMENT_HREF_PREFIX + doc.getId(),
                link != null ? link.getCategory() : null,
                doc.getCreatedAt() != null ? doc.getCreatedAt().toString() : null,
                link != null ? link.getDescription() : null,
                link != null ? link.getExternalId() : null,
                null,
                calendarEvent,
                relatedEntities.isEmpty() ? null : relatedEntities,
                relatedParties.isEmpty() ? null : relatedParties,
                place,
                status,
                validFor);
    }

    public static Map<String, Object> placeToMap(RelatedPlace place) {
        if (place == null) {
            return Map.of();
        }
        Map<String, Object> map = new LinkedHashMap<>();
        if (place.id() != null) {
            map.put("id", place.id());
        }
        if (place.href() != null) {
            map.put("href", place.href());
        }
        if (place.name() != null) {
            map.put("name", place.name());
        }
        if (place.role() != null) {
            map.put("role", place.role());
        }
        if (place.geographicLocation() != null) {
            map.put("geographicLocation", place.geographicLocation());
        }
        if (place.referredType() != null) {
            map.put("@referredType", place.referredType());
        }
        return map;
    }

    public static List<Map<String, Object>> partiesToMaps(List<RelatedParty> parties) {
        if (parties == null) {
            return List.of();
        }
        List<Map<String, Object>> out = new ArrayList<>();
        for (RelatedParty p : parties) {
            Map<String, Object> map = new LinkedHashMap<>();
            if (p.id() != null) {
                map.put("id", p.id());
            }
            if (p.href() != null) {
                map.put("href", p.href());
            }
            if (p.name() != null) {
                map.put("name", p.name());
            }
            if (p.role() != null) {
                map.put("role", p.role());
            }
            if (p.referredType() != null) {
                map.put("@referredType", p.referredType());
            }
            out.add(map);
        }
        return out;
    }

    public static List<Map<String, Object>> entitiesToMaps(List<RelatedEntity> entities) {
        if (entities == null) {
            return List.of();
        }
        List<Map<String, Object>> out = new ArrayList<>();
        for (RelatedEntity e : entities) {
            Map<String, Object> map = new LinkedHashMap<>();
            if (e.id() != null) {
                map.put("id", e.id());
            }
            if (e.href() != null) {
                map.put("href", e.href());
            }
            if (e.name() != null) {
                map.put("name", e.name());
            }
            if (e.role() != null) {
                map.put("role", e.role());
            }
            if (e.referredType() != null) {
                map.put("@referredType", e.referredType());
            }
            out.add(map);
        }
        return out;
    }

    private static RelatedParty mapRelatedParty(Map<String, Object> row) {
        return new RelatedParty(
                stringVal(row.get("id")),
                stringVal(row.get("href")),
                stringVal(row.get("name")),
                stringVal(row.get("role")),
                stringVal(row.getOrDefault("@referredType", row.get("referredType"))));
    }

    private static RelatedEntity mapRelatedEntity(Map<String, Object> row) {
        return new RelatedEntity(
                stringVal(row.get("id")),
                stringVal(row.get("href")),
                stringVal(row.get("name")),
                stringVal(row.get("role")),
                stringVal(row.getOrDefault("@referredType", row.get("referredType"))));
    }

    @SuppressWarnings("unchecked")
    private static RelatedPlace mapRelatedPlace(Map<String, Object> row) {
        Map<String, Object> geo = null;
        Object geoObj = row.get("geographicLocation");
        if (geoObj instanceof Map<?, ?> m) {
            geo = (Map<String, Object>) m;
        }
        return new RelatedPlace(
                stringVal(row.get("id")),
                stringVal(row.get("href")),
                stringVal(row.get("name")),
                stringVal(row.get("role")),
                geo,
                stringVal(row.getOrDefault("@referredType", row.get("referredType"))));
    }

    private static String stringVal(Object value) {
        return value == null ? null : String.valueOf(value);
    }
}
