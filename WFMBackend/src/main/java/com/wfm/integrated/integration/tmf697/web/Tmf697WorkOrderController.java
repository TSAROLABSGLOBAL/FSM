package com.wfm.integrated.integration.tmf697.web;

import com.wfm.integrated.integration.tmf697.Tmf697WorkOrderService;
import com.wfm.integrated.integration.tmf697.dto.Tmf697Dtos.WorkOrder;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/tmf-api/workOrderManagement/v4")
public class Tmf697WorkOrderController {

    private final Tmf697WorkOrderService service;

    public Tmf697WorkOrderController(Tmf697WorkOrderService service) {
        this.service = service;
    }

    @PostMapping("/workOrder")
    public ResponseEntity<WorkOrder> createWorkOrder(
            @RequestBody WorkOrder request,
            @RequestParam(defaultValue = "default") String tenant_id,
            @RequestParam(defaultValue = "true") boolean auto_assign,
            @RequestHeader(value = "X-Correlation-Id", required = false) String correlationId) {
        WorkOrder created = service.create(request, tenant_id, auto_assign, correlationId);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @GetMapping("/workOrder")
    public List<WorkOrder> listWorkOrders() {
        return service.list();
    }

    @GetMapping("/workOrder/{id}")
    public WorkOrder getWorkOrder(@PathVariable String id) {
        return service.get(id);
    }

    @PatchMapping("/workOrder/{id}")
    public WorkOrder patchWorkOrder(@PathVariable String id, @RequestBody Map<String, Object> patch) {
        return service.patch(id, patch);
    }

    @DeleteMapping("/workOrder/{id}")
    public ResponseEntity<Void> deleteWorkOrder(@PathVariable String id) {
        service.delete(id);
        return ResponseEntity.noContent().build();
    }
}
