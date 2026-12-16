package com.wfm.integrated.integration.vendor;

import com.wfm.integrated.vendor.service.VendorService;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** In-process vendor adapter (monolith parity with Python vendor-service HTTP). */
@Component
public class VendorServiceClient {

    private static final Logger log = LoggerFactory.getLogger(VendorServiceClient.class);

    private final VendorService vendorService;

    public VendorServiceClient(VendorService vendorService) {
        this.vendorService = vendorService;
    }

    public List<Map<String, Object>> findAvailableTechnicians(Map<String, ?> queryParams) {
        try {
            List<Map<String, Object>> result = vendorService.findAvailableTechnicians(queryParams);
            return result != null ? result : Collections.emptyList();
        } catch (RuntimeException ex) {
            log.warn("Vendor available technicians failed: {}", ex.getMessage());
            return Collections.emptyList();
        }
    }

    public boolean assignTask(String taskId, String technicianId) {
        try {
            vendorService.assignTask(taskId, technicianId);
            return true;
        } catch (RuntimeException ex) {
            log.warn("Vendor assign failed for task {}: {}", taskId, ex.getMessage());
            return false;
        }
    }

    public void releaseAssignment(String taskId, String technicianId) {
        try {
            vendorService.unassignTask(taskId, technicianId);
        } catch (RuntimeException ex) {
            log.warn("Vendor unassign failed for task {}: {}", taskId, ex.getMessage());
        }
    }
}
