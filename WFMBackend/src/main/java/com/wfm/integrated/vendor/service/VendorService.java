package com.wfm.integrated.vendor.service;

import com.wfm.integrated.common.exception.BusinessRuleViolationException;
import com.wfm.integrated.common.exception.ResourceNotFoundException;
import com.wfm.integrated.vendor.domain.LeadDocument;
import com.wfm.integrated.vendor.domain.TechnicianDocument;
import com.wfm.integrated.vendor.domain.VendorDocument;
import com.wfm.integrated.vendor.repository.LeadRepository;
import com.wfm.integrated.vendor.repository.TechnicianRepository;
import com.wfm.integrated.vendor.repository.VendorRepository;
import com.wfm.integrated.vendor.support.VendorResponseMapper;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

@Service
public class VendorService {

    private final VendorRepository vendorRepository;
    private final TechnicianRepository technicianRepository;
    private final LeadRepository leadRepository;

    public VendorService(
            VendorRepository vendorRepository,
            TechnicianRepository technicianRepository,
            LeadRepository leadRepository) {
        this.vendorRepository = vendorRepository;
        this.technicianRepository = technicianRepository;
        this.leadRepository = leadRepository;
    }

    public Map<String, Object> createVendor(Map<String, Object> body) {
        VendorDocument doc = new VendorDocument();
        doc.setName(stringVal(body.get("name")));
        doc.setDescription(stringVal(body.get("description")));
        doc.setContactEmail(stringVal(body.get("contact_email")));
        doc.setContactPhone(stringVal(body.get("contact_phone")));
        doc.setAddress(stringVal(body.get("address")));
        doc.setTenantId(stringVal(body.get("tenant_id"), "default"));
        doc.setStatus(stringVal(body.get("status"), "active"));
        doc.setCapabilities(stringList(body.get("capabilities")));
        doc.setServiceAreas(stringList(body.get("service_areas")));
        doc.setCreatedAt(Instant.now());
        doc.setUpdatedAt(Instant.now());
        doc = vendorRepository.save(doc);
        return VendorResponseMapper.toVendorMap(doc, 0, 0);
    }

    public Map<String, Object> getVendor(String vendorId) {
        VendorDocument doc =
                vendorRepository
                        .findById(vendorId)
                        .orElseThrow(() -> new ResourceNotFoundException("Vendor not found"));
        int techCount = technicianRepository.findByVendorId(vendorId).size();
        int leadCount = leadRepository.findByVendorId(vendorId).size();
        return VendorResponseMapper.toVendorMap(doc, techCount, leadCount);
    }

    public List<Map<String, Object>> listVendors(int skip, int limit) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (VendorDocument v : vendorRepository.findAll(skip, limit)) {
            int techCount = technicianRepository.findByVendorId(v.getId()).size();
            int leadCount = leadRepository.findByVendorId(v.getId()).size();
            out.add(VendorResponseMapper.toVendorMap(v, techCount, leadCount));
        }
        return out;
    }

    public Map<String, Object> updateVendor(String vendorId, Map<String, Object> patch) {
        VendorDocument doc =
                vendorRepository
                        .findById(vendorId)
                        .orElseThrow(() -> new ResourceNotFoundException("Vendor not found"));
        applyVendorPatch(doc, patch);
        doc.setUpdatedAt(Instant.now());
        doc = vendorRepository.save(doc);
        return VendorResponseMapper.toVendorMap(
                doc,
                technicianRepository.findByVendorId(vendorId).size(),
                leadRepository.findByVendorId(vendorId).size());
    }

    public void deleteVendor(String vendorId) {
        if (vendorRepository.findById(vendorId).isEmpty()) {
            throw new ResourceNotFoundException("Vendor not found");
        }
        vendorRepository.deleteById(vendorId);
    }

    public Map<String, Object> createTechnician(Map<String, Object> body) {
        TechnicianDocument doc = new TechnicianDocument();
        doc.setName(stringVal(body.get("name")));
        doc.setEmail(stringVal(body.get("email")));
        doc.setPhone(stringVal(body.get("phone")));
        doc.setAddress(stringVal(body.get("address")));
        doc.setVendorId(stringVal(body.get("vendor_id")));
        doc.setTenantId(stringVal(body.get("tenant_id"), "default"));
        doc.setSkills(stringList(body.get("skills")));
        doc.setExperienceYears(intVal(body.get("experience_years"), 0));
        if (body.get("availability") instanceof Map<?, ?> av) {
            doc.setAvailability(castMap(av));
        }
        doc.setMaxConcurrentTasks(intVal(body.get("max_concurrent_tasks"), 3));
        doc.setCurrentTaskCount(0);
        if (body.get("location") instanceof Map<?, ?> loc) {
            doc.setLocation(castMap(loc));
        }
        doc.setStatus(stringVal(body.get("status"), "active"));
        doc.setCreatedAt(Instant.now());
        doc.setUpdatedAt(Instant.now());
        doc = technicianRepository.save(doc);
        if (doc.getVendorId() != null) {
            vendorRepository.incrementTechnicianCount(doc.getVendorId(), 1);
        }
        return VendorResponseMapper.toTechnicianMap(doc);
    }

    public Map<String, Object> getTechnician(String technicianId) {
        TechnicianDocument doc =
                technicianRepository
                        .findById(technicianId)
                        .orElseThrow(() -> new ResourceNotFoundException("Technician not found"));
        return VendorResponseMapper.toTechnicianMap(doc);
    }

    public List<Map<String, Object>> listAllTechnicians() {
        return technicianRepository.findAll().stream().map(VendorResponseMapper::toTechnicianMap).toList();
    }

    public List<Map<String, Object>> listTechniciansByVendor(String vendorId) {
        return technicianRepository.findByVendorId(vendorId).stream()
                .map(VendorResponseMapper::toTechnicianMap)
                .toList();
    }

    public Map<String, Object> updateTechnician(String technicianId, Map<String, Object> patch) {
        TechnicianDocument doc =
                technicianRepository
                        .findById(technicianId)
                        .orElseThrow(() -> new ResourceNotFoundException("Technician not found"));
        applyTechnicianPatch(doc, patch);
        doc.setUpdatedAt(Instant.now());
        doc = technicianRepository.save(doc);
        return VendorResponseMapper.toTechnicianMap(doc);
    }

    public void deleteTechnician(String technicianId) {
        TechnicianDocument doc =
                technicianRepository
                        .findById(technicianId)
                        .orElseThrow(() -> new ResourceNotFoundException("Technician not found"));
        technicianRepository.deleteById(technicianId);
        if (doc.getVendorId() != null) {
            vendorRepository.incrementTechnicianCount(doc.getVendorId(), -1);
        }
    }

    public Map<String, Object> createLead(Map<String, Object> body) {
        LeadDocument doc = new LeadDocument();
        doc.setName(stringVal(body.get("name")));
        doc.setEmail(stringVal(body.get("email")));
        doc.setPhone(stringVal(body.get("phone")));
        doc.setVendorId(stringVal(body.get("vendor_id")));
        doc.setTenantId(stringVal(body.get("tenant_id"), "default"));
        doc.setManagedTechnicians(stringList(body.get("managed_technicians")));
        doc.setMaxManagedTechnicians(intVal(body.get("max_managed_technicians"), 10));
        doc.setCurrentManagedCount(doc.getManagedTechnicians().size());
        doc.setStatus(stringVal(body.get("status"), "active"));
        doc.setCreatedAt(Instant.now());
        doc.setUpdatedAt(Instant.now());
        doc = leadRepository.save(doc);
        if (doc.getVendorId() != null) {
            vendorRepository.incrementLeadCount(doc.getVendorId(), 1);
        }
        return VendorResponseMapper.toLeadMap(doc);
    }

    public Map<String, Object> getLead(String leadId) {
        LeadDocument doc =
                leadRepository
                        .findById(leadId)
                        .orElseThrow(() -> new ResourceNotFoundException("Lead not found"));
        return VendorResponseMapper.toLeadMap(doc);
    }

    public List<Map<String, Object>> listLeadsByVendor(String vendorId) {
        return leadRepository.findByVendorId(vendorId).stream().map(VendorResponseMapper::toLeadMap).toList();
    }

    public Map<String, Object> getLeadForTechnician(String technicianId) {
        LeadDocument doc =
                leadRepository
                        .findByTechnicianId(technicianId)
                        .orElseThrow(() -> new ResourceNotFoundException("Lead not found for technician"));
        return VendorResponseMapper.toLeadMap(doc);
    }

    public Map<String, Object> updateLead(String leadId, Map<String, Object> patch) {
        LeadDocument doc =
                leadRepository
                        .findById(leadId)
                        .orElseThrow(() -> new ResourceNotFoundException("Lead not found"));
        applyLeadPatch(doc, patch);
        if (patch.containsKey("managed_technicians")) {
            doc.setCurrentManagedCount(doc.getManagedTechnicians().size());
        }
        doc.setUpdatedAt(Instant.now());
        doc = leadRepository.save(doc);
        return VendorResponseMapper.toLeadMap(doc);
    }

    public void deleteLead(String leadId) {
        LeadDocument doc =
                leadRepository
                        .findById(leadId)
                        .orElseThrow(() -> new ResourceNotFoundException("Lead not found"));
        leadRepository.deleteById(leadId);
        if (doc.getVendorId() != null) {
            vendorRepository.incrementLeadCount(doc.getVendorId(), -1);
        }
    }

    public List<Map<String, Object>> findAvailableTechnicians(Map<String, ?> queryParams) {
        double radiusKm = toDouble(queryParams.get("radius_km"), 50.0);
        Double lat = toNullableDouble(queryParams.get("lat"));
        Double lng = toNullableDouble(queryParams.get("lng"));
        List<String> skills = extractSkills(queryParams.get("skills"));

        List<TechnicianDocument> candidates =
                skills.isEmpty() ? technicianRepository.findActive() : technicianRepository.findActiveBySkills(skills);

        List<Map<String, Object>> results = new ArrayList<>();
        for (TechnicianDocument tech : candidates) {
            if (!"active".equalsIgnoreCase(tech.getStatus())
                    || tech.getCurrentTaskCount() >= tech.getMaxConcurrentTasks()) {
                continue;
            }
            Double distanceKm = null;
            if (lat != null && lng != null) {
                distanceKm = distanceKm(lat, lng, tech.getLocation());
                if (distanceKm == null || distanceKm > radiusKm) {
                    continue;
                }
            }
            Map<String, Object> row = VendorResponseMapper.toTechnicianMap(tech);
            if (distanceKm != null) {
                row.put("distance_km", Math.round(distanceKm * 100.0) / 100.0);
            }
            results.add(row);
        }

        if (lat != null && lng != null) {
            results.sort(
                    Comparator.comparing(
                            m -> {
                                Object d = m.get("distance_km");
                                return d instanceof Number n ? n.doubleValue() : Double.MAX_VALUE;
                            }));
        }
        return results;
    }

    public Map<String, Object> assignTask(String taskId, String technicianId) {
        TechnicianDocument tech =
                technicianRepository
                        .findById(technicianId)
                        .orElseThrow(() -> new ResourceNotFoundException("Technician not found"));
        if (tech.getCurrentTaskCount() >= tech.getMaxConcurrentTasks()) {
            throw new BusinessRuleViolationException("Technician at capacity");
        }
        tech.setCurrentTaskCount(tech.getCurrentTaskCount() + 1);
        technicianRepository.save(tech);
        String leadId = leadRepository.findByTechnicianId(technicianId).map(LeadDocument::getId).orElse(null);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("task_id", taskId);
        result.put("technician_id", technicianId);
        result.put("lead_id", leadId);
        result.put("assigned_at", Instant.now());
        return result;
    }

    public void unassignTask(String taskId, String technicianId) {
        technicianRepository
                .findById(technicianId)
                .ifPresent(
                        tech -> {
                            tech.setCurrentTaskCount(Math.max(0, tech.getCurrentTaskCount() - 1));
                            technicianRepository.save(tech);
                        });
    }

    private static void applyVendorPatch(VendorDocument doc, Map<String, Object> patch) {
        if (patch.get("name") != null) {
            doc.setName(stringVal(patch.get("name")));
        }
        if (patch.get("description") != null) {
            doc.setDescription(stringVal(patch.get("description")));
        }
        if (patch.get("contact_email") != null) {
            doc.setContactEmail(stringVal(patch.get("contact_email")));
        }
        if (patch.get("contact_phone") != null) {
            doc.setContactPhone(stringVal(patch.get("contact_phone")));
        }
        if (patch.get("address") != null) {
            doc.setAddress(stringVal(patch.get("address")));
        }
        if (patch.get("status") != null) {
            doc.setStatus(stringVal(patch.get("status")));
        }
        if (patch.get("capabilities") != null) {
            doc.setCapabilities(stringList(patch.get("capabilities")));
        }
        if (patch.get("service_areas") != null) {
            doc.setServiceAreas(stringList(patch.get("service_areas")));
        }
    }

    private static void applyTechnicianPatch(TechnicianDocument doc, Map<String, Object> patch) {
        if (patch.get("name") != null) {
            doc.setName(stringVal(patch.get("name")));
        }
        if (patch.get("email") != null) {
            doc.setEmail(stringVal(patch.get("email")));
        }
        if (patch.get("phone") != null) {
            doc.setPhone(stringVal(patch.get("phone")));
        }
        if (patch.containsKey("address")) {
            doc.setAddress(stringVal(patch.get("address")));
        }
        if (patch.get("skills") != null) {
            doc.setSkills(stringList(patch.get("skills")));
        }
        if (patch.get("experience_years") != null) {
            doc.setExperienceYears(intVal(patch.get("experience_years"), doc.getExperienceYears()));
        }
        if (patch.get("availability") instanceof Map<?, ?> av) {
            doc.setAvailability(castMap(av));
        }
        if (patch.get("max_concurrent_tasks") != null) {
            doc.setMaxConcurrentTasks(intVal(patch.get("max_concurrent_tasks"), doc.getMaxConcurrentTasks()));
        }
        if (patch.get("status") != null) {
            doc.setStatus(stringVal(patch.get("status")));
        }
    }

    private static void applyLeadPatch(LeadDocument doc, Map<String, Object> patch) {
        if (patch.get("name") != null) {
            doc.setName(stringVal(patch.get("name")));
        }
        if (patch.get("email") != null) {
            doc.setEmail(stringVal(patch.get("email")));
        }
        if (patch.get("phone") != null) {
            doc.setPhone(stringVal(patch.get("phone")));
        }
        if (patch.get("managed_technicians") != null) {
            doc.setManagedTechnicians(stringList(patch.get("managed_technicians")));
        }
        if (patch.get("max_managed_technicians") != null) {
            doc.setMaxManagedTechnicians(intVal(patch.get("max_managed_technicians"), doc.getMaxManagedTechnicians()));
        }
        if (patch.get("status") != null) {
            doc.setStatus(stringVal(patch.get("status")));
        }
    }

    private static List<String> extractSkills(Object skillsParam) {
        if (skillsParam instanceof List<?> list) {
            return list.stream().map(String::valueOf).toList();
        }
        return List.of();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> castMap(Map<?, ?> m) {
        Map<String, Object> out = new LinkedHashMap<>();
        m.forEach((k, v) -> out.put(String.valueOf(k), v));
        return out;
    }

    private static List<String> stringList(Object value) {
        if (value instanceof List<?> list) {
            return list.stream().map(String::valueOf).toList();
        }
        return new ArrayList<>();
    }

    private static String stringVal(Object value) {
        return value != null ? String.valueOf(value) : null;
    }

    private static String stringVal(Object value, String defaultValue) {
        String s = stringVal(value);
        return s != null && !s.isBlank() ? s : defaultValue;
    }

    private static int intVal(Object value, int defaultValue) {
        if (value instanceof Number n) {
            return n.intValue();
        }
        if (value != null) {
            try {
                return Integer.parseInt(String.valueOf(value));
            } catch (NumberFormatException ignored) {
                return defaultValue;
            }
        }
        return defaultValue;
    }

    @SuppressWarnings("unchecked")
    private static Double distanceKm(double lat, double lng, Map<String, Object> location) {
        if (location == null || location.isEmpty()) {
            return null;
        }
        Double techLat = toNullableDouble(location.get("lat"));
        if (techLat == null) {
            techLat = toNullableDouble(location.get("latitude"));
        }
        Double techLng = toNullableDouble(location.get("lng"));
        if (techLng == null) {
            techLng = toNullableDouble(location.get("longitude"));
        }
        if (techLat == null || techLng == null) {
            return null;
        }
        double dLat = Math.toRadians(techLat - lat);
        double dLng = Math.toRadians(techLng - lng);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat))
                        * Math.cos(Math.toRadians(techLat))
                        * Math.sin(dLng / 2)
                        * Math.sin(dLng / 2);
        double c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
        return 6371.0 * c;
    }

    private static double toDouble(Object value, double defaultValue) {
        if (value instanceof Number n) {
            return n.doubleValue();
        }
        if (value != null) {
            try {
                return Double.parseDouble(String.valueOf(value));
            } catch (NumberFormatException ignored) {
                return defaultValue;
            }
        }
        return defaultValue;
    }

    private static Double toNullableDouble(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number n) {
            return n.doubleValue();
        }
        try {
            return Double.parseDouble(String.valueOf(value));
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}
