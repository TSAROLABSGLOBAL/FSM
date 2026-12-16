package com.wfm.inventorystub.material;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.http.HttpStatus;

/**
 * Business or request failure from the Material Inventory API.
 * The handler renders {@code code}, {@code message}, and {@code retryable}.
 */
public final class MaterialInventoryException extends RuntimeException {

    private final HttpStatus status;
    private final String code;
    private final boolean retryable;
    private final Map<String, Object> details;

    private MaterialInventoryException(HttpStatus status, String code, String message, boolean retryable,
                                       Map<String, Object> details) {
        super(message);
        this.status = status;
        this.code = code;
        this.retryable = retryable;
        this.details = details;
    }

    public static MaterialInventoryException badRequest(String code, String message) {
        return new MaterialInventoryException(HttpStatus.BAD_REQUEST, code, message, false, Map.of());
    }

    public static MaterialInventoryException notFound(String code, String message, Map<String, Object> details) {
        return new MaterialInventoryException(HttpStatus.NOT_FOUND, code, message, false, details);
    }

    public static MaterialInventoryException conflict(String code, String message, Map<String, Object> details) {
        return new MaterialInventoryException(HttpStatus.CONFLICT, code, message, false, details);
    }

    public HttpStatus status() {
        return status;
    }

    public String code() {
        return code;
    }

    public boolean retryable() {
        return retryable;
    }

    public Map<String, Object> details() {
        return details;
    }

    public static Map<String, Object> details(Object... keysAndValues) {
        Map<String, Object> details = new LinkedHashMap<>();
        for (int i = 0; i < keysAndValues.length; i += 2) {
            Object value = keysAndValues[i + 1];
            if (value != null) {
                details.put((String) keysAndValues[i], value);
            }
        }
        return Collections.unmodifiableMap(details);
    }
}
