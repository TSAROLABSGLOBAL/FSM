package com.wfm.integrated.vision.engine;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.stereotype.Component;

@Component
public class ExpressionEvaluator {

    private final EvidencePathResolver pathResolver;

    public ExpressionEvaluator(EvidencePathResolver pathResolver) {
        this.pathResolver = pathResolver;
    }

    public boolean evaluate(Map<String, Object> expression, RuleEvaluationContext context) {
        if (expression == null || expression.isEmpty()) {
            return false;
        }
        String operator = stringValue(expression.get("operator"));
        if (operator == null) {
            return false;
        }
        return switch (operator) {
            case "EQUALS" -> equalsValue(expression, context);
            case "NOT_EMPTY" -> notEmpty(expression, context);
            case "BETWEEN" -> between(expression, context);
            case "ALL" -> all(expression, context);
            case "CONTAINS" -> contains(expression, context);
            case "MATCH_CONTEXT" -> matchContext(expression, context);
            case "GPS_WITHIN" -> gpsWithin(expression, context);
            case "TIMESTAMP_WITHIN" -> timestampWithin(expression, context);
            case "OPENCV_QUALITY_PASS" -> opencvQualityPass(expression, context);
            case "UNIQUE_HASH" -> uniqueHash(context);
            default -> false;
        };
    }

    private boolean equalsValue(Map<String, Object> expression, RuleEvaluationContext context) {
        Object left = resolveOperand(expression.get("left"), context);
        Object right = resolveOperand(expression.get("right"), context);
        if (left == null && right == null) {
            return true;
        }
        if (left == null || right == null) {
            return false;
        }
        if (left instanceof Number leftNum && right instanceof Number rightNum) {
            return Double.compare(leftNum.doubleValue(), rightNum.doubleValue()) == 0;
        }
        if (left instanceof Boolean || right instanceof Boolean) {
            return Objects.equals(asBoolean(left), asBoolean(right));
        }
        return Objects.equals(normalizeString(left), normalizeString(right));
    }

    private boolean notEmpty(Map<String, Object> expression, RuleEvaluationContext context) {
        Object value = resolveOperand(expression.get("left"), context);
        if (value == null) {
            return false;
        }
        if (value instanceof String text) {
            return !text.isBlank();
        }
        if (value instanceof Collection<?> collection) {
            return !collection.isEmpty();
        }
        return true;
    }

    @SuppressWarnings("unchecked")
    private boolean between(Map<String, Object> expression, RuleEvaluationContext context) {
        Object left = resolveOperand(expression.get("left"), context);
        Object right = expression.get("right");
        if (left == null || !(right instanceof List<?> bounds) || bounds.size() < 2) {
            return false;
        }
        Double value = asDouble(left);
        Double min = asDouble(bounds.get(0));
        Double max = asDouble(bounds.get(1));
        if (value == null || min == null || max == null) {
            return false;
        }
        return value >= min && value <= max;
    }

    @SuppressWarnings("unchecked")
    private boolean all(Map<String, Object> expression, RuleEvaluationContext context) {
        Object conditions = expression.get("conditions");
        if (!(conditions instanceof List<?> list)) {
            return false;
        }
        for (Object item : list) {
            if (!(item instanceof Map<?, ?> condition)) {
                return false;
            }
            if (!evaluate((Map<String, Object>) condition, context)) {
                return false;
            }
        }
        return true;
    }

    private boolean contains(Map<String, Object> expression, RuleEvaluationContext context) {
        Object left = resolveOperand(expression.get("left"), context);
        Object right = resolveOperand(expression.get("right"), context);
        if (left == null || right == null) {
            return false;
        }
        return normalizeString(left).toUpperCase().contains(normalizeString(right).toUpperCase());
    }

    @SuppressWarnings("unchecked")
    private boolean matchContext(Map<String, Object> expression, RuleEvaluationContext context) {
        Object left = resolveOperand(expression.get("left"), context);
        Object right = expression.get("right");
        if (left == null || !(right instanceof List<?> allowed)) {
            return false;
        }
        String actual = normalizeString(left).toUpperCase();
        for (Object candidate : allowed) {
            if (actual.equals(normalizeString(candidate).toUpperCase())) {
                return true;
            }
        }
        return false;
    }

    @SuppressWarnings("unchecked")
    private boolean gpsWithin(Map<String, Object> expression, RuleEvaluationContext context) {
        Object gps = pathResolver.resolve("metadata.gps", context);
        if (!(gps instanceof Map<?, ?> gpsMap)) {
            Object lat = context.currentPhotoMetadata().get("latitude");
            Object lng = context.currentPhotoMetadata().get("longitude");
            if (lat == null || lng == null) {
                return false;
            }
            gps = Map.of("latitude", lat, "longitude", lng);
        }
        Object location = resolveOperand(expression.get("right"), context);
        if (!(location instanceof Map<?, ?> locationMap)) {
            return false;
        }
        Map<String, Object> params = (Map<String, Object>) expression.getOrDefault("params", Map.of());
        double radiusMeters = asDouble(params.get("radiusMeters")) != null ? asDouble(params.get("radiusMeters")) : 500d;
        Double lat1 = asDouble(((Map<?, ?>) gps).get("latitude"));
        Double lng1 = asDouble(((Map<?, ?>) gps).get("longitude"));
        Double lat2 = asDouble(locationMap.get("latitude"));
        Double lng2 = asDouble(locationMap.get("longitude"));
        if (lat1 == null || lng1 == null || lat2 == null || lng2 == null) {
            return false;
        }
        return haversineMeters(lat1, lng1, lat2, lng2) <= radiusMeters;
    }

    @SuppressWarnings("unchecked")
    private boolean timestampWithin(Map<String, Object> expression, RuleEvaluationContext context) {
        Object capturedAt = pathResolver.resolve("metadata.capturedAt", context);
        if (capturedAt == null) {
            return false;
        }
        Object window = resolveOperand(expression.get("right"), context);
        if (!(window instanceof Map<?, ?> windowMap)) {
            return false;
        }
        Instant instant = capturedAt instanceof Instant value ? value : Instant.parse(capturedAt.toString());
        Instant start = parseInstant(windowMap.get("start"));
        Instant end = parseInstant(windowMap.get("end"));
        if (start == null || end == null) {
            return false;
        }
        return !instant.isBefore(start) && !instant.isAfter(end);
    }

    private boolean opencvQualityPass(Map<String, Object> expression, RuleEvaluationContext context) {
        Object opencv = pathResolver.resolve("metadata.opencv", context);
        if (opencv == null) {
            return true;
        }
        if (opencv instanceof Map<?, ?> map) {
            Object pass = map.get("qualityPass");
            return pass == null || Boolean.TRUE.equals(pass);
        }
        return true;
    }

    private boolean uniqueHash(RuleEvaluationContext context) {
        List<EvidenceContext.PhotoEvidence> photos = context.photos();
        if (photos == null || photos.isEmpty()) {
            return true;
        }
        long distinct = photos.stream()
                .map(EvidenceContext.PhotoEvidence::contentHash)
                .filter(Objects::nonNull)
                .distinct()
                .count();
        return distinct == photos.size();
    }

    public String describeOperand(Object operand, RuleEvaluationContext context) {
        return formatDisplay(resolveOperand(operand, context));
    }

    private Object resolveOperand(Object operand, RuleEvaluationContext context) {
        if (operand instanceof String path && path.contains(".")) {
            return pathResolver.resolve(path, context);
        }
        return operand;
    }

    private static String formatDisplay(Object value) {
        if (value == null) {
            return "—";
        }
        return value.toString();
    }

    private static String stringValue(Object value) {
        return value != null ? value.toString() : null;
    }

    private static String normalizeString(Object value) {
        return value != null ? value.toString().trim() : "";
    }

    private static Boolean asBoolean(Object value) {
        if (value instanceof Boolean bool) {
            return bool;
        }
        if (value == null) {
            return null;
        }
        return Boolean.parseBoolean(value.toString());
    }

    private static Double asDouble(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number number) {
            return number.doubleValue();
        }
        try {
            return Double.parseDouble(value.toString());
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static Instant parseInstant(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Instant instant) {
            return instant;
        }
        return Instant.parse(value.toString());
    }

    private static double haversineMeters(double lat1, double lng1, double lat2, double lng2) {
        double earthRadius = 6371000d;
        double dLat = Math.toRadians(lat2 - lat1);
        double dLng = Math.toRadians(lng2 - lng1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1))
                        * Math.cos(Math.toRadians(lat2))
                        * Math.sin(dLng / 2)
                        * Math.sin(dLng / 2);
        return earthRadius * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
    }
}
