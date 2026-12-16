package com.wfm.inventorystub.material;

import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Material Inventory errors use this body. Device endpoints keep Spring's default error shape;
 * they do not throw {@link MaterialInventoryException}.
 */
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class MaterialInventoryExceptionHandler {

    @ExceptionHandler(MaterialInventoryException.class)
    public ResponseEntity<Map<String, Object>> handle(MaterialInventoryException ex) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("code", ex.code());
        body.put("message", ex.getMessage());
        body.put("retryable", ex.retryable());
        body.putAll(ex.details());
        return ResponseEntity.status(ex.status()).body(body);
    }
}
