package com.wfm.integrated.vendor.support;

import com.wfm.integrated.vendor.domain.LeadDocument;
import com.wfm.integrated.vendor.domain.TechnicianDocument;
import com.wfm.integrated.vendor.domain.VendorDocument;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class VendorResponseMapper {

    private VendorResponseMapper() {}

    public static Map<String, Object> toVendorMap(VendorDocument v, int technicianCount, int leadCount) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", v.getId());
        m.put("_id", v.getId());
        m.put("tenant_id", v.getTenantId());
        m.put("name", v.getName());
        m.put("description", v.getDescription());
        m.put("contact_email", v.getContactEmail());
        m.put("contact_phone", v.getContactPhone());
        m.put("address", v.getAddress());
        m.put("status", v.getStatus());
        m.put("capabilities", v.getCapabilities());
        m.put("service_areas", v.getServiceAreas());
        m.put("technician_count", technicianCount);
        m.put("lead_count", leadCount);
        m.put("created_at", v.getCreatedAt());
        m.put("updated_at", v.getUpdatedAt());
        return m;
    }

    public static Map<String, Object> toTechnicianMap(TechnicianDocument t) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", t.getId());
        m.put("_id", t.getId());
        m.put("tenant_id", t.getTenantId());
        m.put("name", t.getName());
        m.put("email", t.getEmail());
        m.put("phone", t.getPhone());
        m.put("address", t.getAddress());
        m.put("vendor_id", t.getVendorId());
        m.put("skills", t.getSkills());
        m.put("experience_years", t.getExperienceYears());
        m.put("availability", t.getAvailability());
        m.put("max_concurrent_tasks", t.getMaxConcurrentTasks());
        m.put("current_task_count", t.getCurrentTaskCount());
        m.put("location", t.getLocation());
        m.put("status", t.getStatus());
        m.put("created_at", t.getCreatedAt());
        m.put("updated_at", t.getUpdatedAt());
        return m;
    }

    public static Map<String, Object> toLeadMap(LeadDocument l) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", l.getId());
        m.put("_id", l.getId());
        m.put("tenant_id", l.getTenantId());
        m.put("name", l.getName());
        m.put("email", l.getEmail());
        m.put("phone", l.getPhone());
        m.put("vendor_id", l.getVendorId());
        m.put("managed_technicians", l.getManagedTechnicians());
        m.put("max_managed_technicians", l.getMaxManagedTechnicians());
        m.put("current_managed_count", l.getCurrentManagedCount());
        m.put("status", l.getStatus());
        m.put("created_at", l.getCreatedAt());
        m.put("updated_at", l.getUpdatedAt());
        return m;
    }
}
