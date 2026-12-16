package com.wfm.integrated.territory;

import com.wfm.integrated.order.domain.OrderDocument;
import com.wfm.integrated.process.domain.TaskInstanceDocument;
import java.util.Map;
import java.util.Optional;

/** Extracts lat/lng from order payload, task location, or nested input data. */
public final class TerritoryLocationExtractor {

    private TerritoryLocationExtractor() {}

    public static Optional<GeoPoint> fromOrder(OrderDocument order) {
        if (order == null) {
            return Optional.empty();
        }
        Optional<GeoPoint> fromPayload = fromMap(order.getPayload());
        if (fromPayload.isPresent()) {
            return fromPayload;
        }
        return Optional.empty();
    }

    public static Optional<GeoPoint> fromTask(TaskInstanceDocument task, OrderDocument order) {
        if (task != null && task.getLocation() != null && !task.getLocation().isEmpty()) {
            Optional<GeoPoint> fromTaskLocation = fromMap(task.getLocation());
            if (fromTaskLocation.isPresent()) {
                return fromTaskLocation;
            }
        }
        if (task != null && task.getInputData() != null) {
            Object nested = task.getInputData().get("location");
            if (nested instanceof Map<?, ?> map) {
                Optional<GeoPoint> fromInput = fromMap(cast(map));
                if (fromInput.isPresent()) {
                    return fromInput;
                }
            }
            Optional<GeoPoint> fromInputRoot = fromMap(task.getInputData());
            if (fromInputRoot.isPresent()) {
                return fromInputRoot;
            }
        }
        return fromOrder(order);
    }

    static Optional<GeoPoint> fromMap(Map<String, Object> map) {
        if (map == null || map.isEmpty()) {
            return Optional.empty();
        }
        Double lat = firstDouble(map, "lat", "latitude", "y");
        Double lng = firstDouble(map, "lng", "lon", "longitude", "x");
        if (lat != null && lng != null) {
            return Optional.of(new GeoPoint(lat, lng));
        }
        Object nested = map.get("location");
        if (nested instanceof Map<?, ?> nestedMap) {
            return fromMap(cast(nestedMap));
        }
        Object geo = map.get("geographicLocation");
        if (geo instanceof Map<?, ?> geoMap) {
            return fromMap(cast(geoMap));
        }
        return Optional.empty();
    }

    private static Double firstDouble(Map<String, Object> map, String... keys) {
        for (String key : keys) {
            Object value = map.get(key);
            Double parsed = toDouble(value);
            if (parsed != null) {
                return parsed;
            }
        }
        return null;
    }

    private static Double toDouble(Object value) {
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

    @SuppressWarnings("unchecked")
    private static Map<String, Object> cast(Map<?, ?> map) {
        Map<String, Object> out = new java.util.LinkedHashMap<>();
        map.forEach((k, v) -> out.put(String.valueOf(k), v));
        return out;
    }

    public record GeoPoint(double lat, double lng) {}
}
