package com.wfm.integrated.integration.tmf697.web;

import com.wfm.integrated.integration.tmf697.Tmf697WorkOrderService;
import com.wfm.integrated.integration.tmf697.dto.Tmf697Dtos.CancelWorkOrder;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/tmf-api/workOrderManagement/v4")
public class Tmf697CancelWorkOrderController {

    private final Tmf697WorkOrderService service;

    public Tmf697CancelWorkOrderController(Tmf697WorkOrderService service) {
        this.service = service;
    }

    @PostMapping("/cancelWorkOrder")
    public ResponseEntity<CancelWorkOrder> createCancel(@RequestBody Map<String, Object> body) {
        String workOrderId = extractWorkOrderId(body);
        String reason = body.get("cancellationReason") != null ? String.valueOf(body.get("cancellationReason")) : null;
        CancelWorkOrder cancel = service.createCancel(workOrderId, reason);
        return ResponseEntity.status(HttpStatus.CREATED).body(cancel);
    }

    @GetMapping("/cancelWorkOrder")
    public List<CancelWorkOrder> listCancels() {
        return service.listCancels();
    }

    @GetMapping("/cancelWorkOrder/{id}")
    public CancelWorkOrder getCancel(@PathVariable String id) {
        return service.getCancel(id);
    }

    @SuppressWarnings("unchecked")
    private static String extractWorkOrderId(Map<String, Object> body) {
        Object workOrder = body.get("workOrder");
        if (workOrder instanceof Map<?, ?> map) {
            Object id = ((Map<String, Object>) map).get("id");
            if (id != null) {
                return String.valueOf(id);
            }
        }
        Object id = body.get("workOrderId");
        if (id != null) {
            return String.valueOf(id);
        }
        throw new IllegalArgumentException("workOrder.id is required");
    }
}
