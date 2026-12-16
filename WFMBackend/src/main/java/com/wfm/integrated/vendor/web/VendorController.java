package com.wfm.integrated.vendor.web;

import com.wfm.integrated.vendor.service.VendorService;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class VendorController {

    private final VendorService vendorService;

    public VendorController(VendorService vendorService) {
        this.vendorService = vendorService;
    }

    @PostMapping("/vendors")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> createVendor(@RequestBody Map<String, Object> body) {
        return vendorService.createVendor(body);
    }

    @GetMapping("/vendors/{vendorId}")
    public Map<String, Object> getVendor(@PathVariable String vendorId) {
        return vendorService.getVendor(vendorId);
    }

    @GetMapping("/vendors")
    public List<Map<String, Object>> listVendors(
            @RequestParam(defaultValue = "0") int skip, @RequestParam(defaultValue = "100") int limit) {
        return vendorService.listVendors(skip, limit);
    }

    @PutMapping("/vendors/{vendorId}")
    public Map<String, Object> updateVendor(
            @PathVariable String vendorId, @RequestBody Map<String, Object> body) {
        return vendorService.updateVendor(vendorId, body);
    }

    @DeleteMapping("/vendors/{vendorId}")
    public Map<String, String> deleteVendor(@PathVariable String vendorId) {
        vendorService.deleteVendor(vendorId);
        return Map.of("message", "Vendor deleted successfully");
    }

    @PostMapping("/technicians")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> createTechnician(@RequestBody Map<String, Object> body) {
        return vendorService.createTechnician(body);
    }

    @GetMapping("/technicians")
    public List<Map<String, Object>> listTechnicians() {
        return vendorService.listAllTechnicians();
    }

    @GetMapping("/technicians/available")
    public List<Map<String, Object>> getAvailableTechnicians(
            @RequestParam(required = false) List<String> skills,
            @RequestParam(required = false) Double lat,
            @RequestParam(required = false) Double lng,
            @RequestParam(defaultValue = "50") double radius_km) {
        Map<String, Object> params = new java.util.HashMap<>();
        if (skills != null && !skills.isEmpty()) {
            params.put("skills", skills);
        }
        if (lat != null) {
            params.put("lat", lat);
        }
        if (lng != null) {
            params.put("lng", lng);
        }
        params.put("radius_km", radius_km);
        return vendorService.findAvailableTechnicians(params);
    }

    @GetMapping("/vendors/{vendorId}/technicians")
    public List<Map<String, Object>> getTechniciansByVendor(@PathVariable String vendorId) {
        return vendorService.listTechniciansByVendor(vendorId);
    }

    @GetMapping("/technicians/{technicianId}")
    public Map<String, Object> getTechnician(@PathVariable String technicianId) {
        return vendorService.getTechnician(technicianId);
    }

    @PutMapping("/technicians/{technicianId}")
    public Map<String, Object> updateTechnician(
            @PathVariable String technicianId, @RequestBody Map<String, Object> body) {
        return vendorService.updateTechnician(technicianId, body);
    }

    @DeleteMapping("/technicians/{technicianId}")
    public Map<String, String> deleteTechnician(@PathVariable String technicianId) {
        vendorService.deleteTechnician(technicianId);
        return Map.of("message", "Technician deleted successfully");
    }

    @PostMapping("/leads")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> createLead(@RequestBody Map<String, Object> body) {
        return vendorService.createLead(body);
    }

    @GetMapping("/leads/{leadId}")
    public Map<String, Object> getLead(@PathVariable String leadId) {
        return vendorService.getLead(leadId);
    }

    @GetMapping("/vendors/{vendorId}/leads")
    public List<Map<String, Object>> getLeadsByVendor(@PathVariable String vendorId) {
        return vendorService.listLeadsByVendor(vendorId);
    }

    @GetMapping("/technicians/{technicianId}/lead")
    public Map<String, Object> getLeadForTechnician(@PathVariable String technicianId) {
        return vendorService.getLeadForTechnician(technicianId);
    }

    @PutMapping("/leads/{leadId}")
    public Map<String, Object> updateLead(@PathVariable String leadId, @RequestBody Map<String, Object> body) {
        return vendorService.updateLead(leadId, body);
    }

    @DeleteMapping("/leads/{leadId}")
    public Map<String, String> deleteLead(@PathVariable String leadId) {
        vendorService.deleteLead(leadId);
        return Map.of("message", "Lead deleted successfully");
    }

    @PostMapping("/tasks/{taskId}/assign")
    public Map<String, Object> assignTask(
            @PathVariable String taskId, @RequestParam String technician_id) {
        return vendorService.assignTask(taskId, technician_id);
    }

    @DeleteMapping("/tasks/{taskId}/unassign")
    public Map<String, String> unassignTask(
            @PathVariable String taskId, @RequestParam String technician_id) {
        vendorService.unassignTask(taskId, technician_id);
        return Map.of("message", "Task unassigned successfully");
    }
}
