package com.wfm.integrated.vendor.repository;

import com.wfm.integrated.common.util.IdGenerator;
import com.wfm.integrated.vendor.domain.LeadDocument;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

@Repository
public class LeadRepository {

    private final LeadSpringRepository jpa;

    public LeadRepository(LeadSpringRepository jpa) {
        this.jpa = jpa;
    }

    public LeadDocument save(LeadDocument doc) {
        if (doc.getId() == null || doc.getId().isBlank()) {
            doc.setId(IdGenerator.newId());
        }
        doc.setUpdatedAt(Instant.now());
        return jpa.save(doc);
    }

    public Optional<LeadDocument> findById(String id) {
        if (!IdGenerator.isValidId(id)) {
            return Optional.empty();
        }
        return jpa.findById(id);
    }

    public List<LeadDocument> findByVendorId(String vendorId) {
        return jpa.findByVendorId(vendorId);
    }

    public Optional<LeadDocument> findByTechnicianId(String technicianId) {
        return jpa.findByManagedTechnician(technicianId);
    }

    public void deleteById(String id) {
        if (IdGenerator.isValidId(id)) {
            jpa.deleteById(id);
        }
    }
}
