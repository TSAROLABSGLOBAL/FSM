package com.wfm.integrated.vendor.repository;

import com.wfm.integrated.common.util.IdGenerator;
import com.wfm.integrated.vendor.domain.TechnicianDocument;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class TechnicianRepository {

    private final TechnicianSpringRepository jpa;

    public TechnicianRepository(TechnicianSpringRepository jpa) {
        this.jpa = jpa;
    }

    public Optional<TechnicianDocument> findById(String id) {
        if (IdGenerator.isValidId(id)) {
            Optional<TechnicianDocument> byId = jpa.findById(id);
            if (byId.isPresent()) {
                return byId;
            }
        }
        return jpa.findById(id);
    }

    public Optional<TechnicianDocument> findByEmailIgnoreCaseAndStatus(String email, String status) {
        return jpa.findByEmailIgnoreCaseAndStatus(email, status);
    }

    public Optional<TechnicianDocument> findByEmailIgnoreCase(String email) {
        if (email == null || email.isBlank()) {
            return Optional.empty();
        }
        return jpa.findFirstByEmailIgnoreCase(email.trim());
    }

    public List<TechnicianDocument> findAll() {
        return jpa.findAll();
    }

    public List<TechnicianDocument> findAllDocuments() {
        return jpa.findAll();
    }

    public List<TechnicianDocument> findByVendorId(String vendorId) {
        return jpa.findByVendorId(vendorId);
    }

    public List<TechnicianDocument> findActive() {
        return jpa.findByStatus("active");
    }

    public List<TechnicianDocument> findActiveBySkills(List<String> skills) {
        List<TechnicianDocument> active = findActive();
        if (skills == null || skills.isEmpty()) {
            return active;
        }
        List<String> normalizedRequired =
                skills.stream().map(s -> s == null ? "" : s.trim().toLowerCase()).filter(s -> !s.isEmpty()).toList();
        return active.stream()
                .filter(t -> {
                    if (t.getSkills() == null || t.getSkills().isEmpty()) {
                        return false;
                    }
                    List<String> techSkills =
                            t.getSkills().stream()
                                    .map(s -> s == null ? "" : s.trim().toLowerCase())
                                    .toList();
                    return normalizedRequired.stream().anyMatch(techSkills::contains);
                })
                .toList();
    }

    public TechnicianDocument save(TechnicianDocument doc) {
        if (doc.getId() == null || doc.getId().isBlank()) {
            doc.setId(IdGenerator.newId());
        }
        doc.setUpdatedAt(Instant.now());
        return jpa.save(doc);
    }

    public void deleteById(String id) {
        if (IdGenerator.isValidId(id)) {
            jpa.deleteById(id);
        } else {
            jpa.deleteById(id);
        }
    }

    @Transactional
    public boolean addCalendarEntry(String technicianId, String start, String end, String type) {
        return jpa.findById(technicianId)
                .map(tech -> {
                    List<Map<String, Object>> calendar =
                            tech.getCalendar() != null ? new ArrayList<>(tech.getCalendar()) : new ArrayList<>();
                    calendar.add(Map.of(
                            "start", start,
                            "end", end,
                            "type", type != null ? type : "appointment"));
                    tech.setCalendar(calendar);
                    tech.setUpdatedAt(Instant.now());
                    jpa.save(tech);
                    return true;
                })
                .orElse(false);
    }

    @Transactional
    public boolean removeCalendarEntry(String technicianId, String start, String end) {
        Optional<TechnicianDocument> opt = jpa.findById(technicianId);
        if (opt.isEmpty()) {
            return false;
        }
        TechnicianDocument tech = opt.get();
        Instant wantStart = parseInstant(start);
        Instant wantEnd = parseInstant(end);
        if (wantStart == null || wantEnd == null) {
            return false;
        }
        List<Map<String, Object>> calendar = tech.getCalendar();
        if (calendar == null || calendar.isEmpty()) {
            return false;
        }
        List<Map<String, Object>> next = new ArrayList<>();
        boolean removed = false;
        for (Map<String, Object> ent : calendar) {
            Instant es = parseInstant(String.valueOf(ent.get("start")));
            Instant ee = parseInstant(String.valueOf(ent.get("end")));
            if (!removed && es != null && ee != null && es.equals(wantStart) && ee.equals(wantEnd)) {
                removed = true;
                continue;
            }
            next.add(ent);
        }
        if (!removed) {
            return false;
        }
        tech.setCalendar(next);
        tech.setUpdatedAt(Instant.now());
        jpa.save(tech);
        return true;
    }

    public List<Map<String, Object>> calendarFor(String technicianId) {
        return jpa.findById(technicianId)
                .map(tech -> {
                    if (tech.getCalendar() == null) {
                        return List.<Map<String, Object>>of();
                    }
                    return tech.getCalendar();
                })
                .orElse(List.of());
    }

    private static Instant parseInstant(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Instant.parse(value);
        } catch (Exception ex) {
            return null;
        }
    }
}
