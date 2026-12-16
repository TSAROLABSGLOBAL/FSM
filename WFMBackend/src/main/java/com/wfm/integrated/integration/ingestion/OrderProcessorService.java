package com.wfm.integrated.integration.ingestion;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

@Service
public class OrderProcessorService {

    private final XmlOrderParser xmlOrderParser;
    private final ExtractionRulesEngine extractionRulesEngine;
    private final ObjectMapper objectMapper;

    public OrderProcessorService(
            XmlOrderParser xmlOrderParser,
            ExtractionRulesEngine extractionRulesEngine,
            ObjectMapper objectMapper) {
        this.xmlOrderParser = xmlOrderParser;
        this.extractionRulesEngine = extractionRulesEngine;
        this.objectMapper = objectMapper;
    }

    public Map<String, Object> processOrder(String payload, String payloadType, String tenantId) {
        Map<String, Object> parsedPayload;
        String rawPayload;
        if ("XML".equalsIgnoreCase(payloadType)) {
            rawPayload = payload;
            parsedPayload = xmlOrderParser.parseServiceOrder(payload);
        } else if ("JSON".equalsIgnoreCase(payloadType)) {
            rawPayload = payload;
            parsedPayload = parseJsonPayload(payload);
        } else {
            rawPayload = payload;
            parsedPayload = Map.of();
        }

        List<Map<String, Object>> processes = extractionRulesEngine.identifyProcesses(parsedPayload);
        List<Map<String, Object>> tasks = extractionRulesEngine.identifyTasks(parsedPayload);

        Map<String, Object> result = new HashMap<>();
        result.put("raw_payload", rawPayload);
        result.put("parsed_payload", parsedPayload);
        result.put("payload_type", payloadType);
        result.put("identified_processes", processes);
        result.put("identified_tasks", tasks);
        result.put("external_id", parsedPayload.getOrDefault("externalId", parsedPayload.get("id")));
        result.put("category", parsedPayload.get("category"));
        result.put("priority", parsedPayload.getOrDefault("priority", "medium"));
        result.put("description", parsedPayload.get("description"));
        result.put("customer_id", extractCustomerId(parsedPayload));
        result.put("requested_completion_date", parsedPayload.get("requestedCompletionDate"));
        result.put("location", extractLocation(parsedPayload));
        result.put("tenant_id", tenantId);
        return result;
    }

    private Map<String, Object> parseJsonPayload(String payload) {
        if (payload == null || payload.isBlank()) {
            return Map.of();
        }
        try {
            return objectMapper.readValue(payload, new TypeReference<Map<String, Object>>() {});
        } catch (IOException ex) {
            throw new IllegalArgumentException("Invalid JSON order payload: " + ex.getMessage(), ex);
        }
    }

    @SuppressWarnings("unchecked")
    private static String extractCustomerId(Map<String, Object> parsedPayload) {
        Object parties = parsedPayload.get("relatedParty");
        if (parties instanceof List<?> list) {
            for (Object partyObj : list) {
                if (partyObj instanceof Map<?, ?> party) {
                    if ("Customer".equals(String.valueOf(((Map<String, Object>) party).get("role")))) {
                        return String.valueOf(((Map<String, Object>) party).get("id"));
                    }
                }
            }
        }
        return null;
    }

  @SuppressWarnings("unchecked")
    private static Map<String, Object> extractLocation(Map<String, Object> parsedPayload) {
        Map<String, Object> fromItems = extractLocationFromServiceItems(parsedPayload);
        if (!fromItems.isEmpty()) {
            return fromItems;
        }
        Object loc = parsedPayload.get("location");
        if (loc instanceof Map<?, ?> map) {
            Map<String, Object> normalized = new HashMap<>();
            map.forEach((k, v) -> normalized.put(String.valueOf(k), v));
            if (!normalized.containsKey("lon") && normalized.get("lng") != null) {
                normalized.put("lon", normalized.get("lng"));
            }
            return normalized;
        }
        return Map.of();
    }

  @SuppressWarnings("unchecked")
    private static Map<String, Object> extractLocationFromServiceItems(Map<String, Object> parsedPayload) {
        Object itemsObj = parsedPayload.get("serviceOrderItem");
        if (!(itemsObj instanceof List<?> items) || items.isEmpty()) {
            return Map.of();
        }
        Object first = items.get(0);
        if (!(first instanceof Map<?, ?> item)) {
            return Map.of();
        }
        Object service = ((Map<String, Object>) item).get("service");
        if (!(service instanceof Map<?, ?> serviceMap)) {
            return Map.of();
        }
        Object places = ((Map<String, Object>) serviceMap).get("place");
        if (!(places instanceof List<?> placeList) || placeList.isEmpty()) {
            return Map.of();
        }
        Object place = placeList.get(0);
        if (!(place instanceof Map<?, ?> placeMap)) {
            return Map.of();
        }
        Object geo = ((Map<String, Object>) placeMap).get("geographicLocation");
        if (!(geo instanceof Map<?, ?> geoMap)) {
            return Map.of();
        }
        Object siteA = ((Map<String, Object>) geoMap).get("siteA");
        if (siteA instanceof Map<?, ?> site) {
            Map<String, Object> location = new HashMap<>();
            location.put("lat", ((Map<String, Object>) site).get("latitude"));
            location.put("lng", ((Map<String, Object>) site).get("longitude"));
            location.put("address", ((Map<String, Object>) site).get("address"));
            location.put("city", ((Map<String, Object>) placeMap).get("city"));
            location.put("postalCode", ((Map<String, Object>) placeMap).get("postalCode"));
            location.put("country", ((Map<String, Object>) placeMap).get("country"));
            return location;
        }
        return Map.of();
    }
}
