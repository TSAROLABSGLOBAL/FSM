package com.wfm.integrated.vendor.repository;

import com.wfm.integrated.common.util.IdGenerator;
import com.wfm.integrated.vendor.domain.VendorDocument;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class VendorRepository {

    private final VendorSpringRepository jpa;

    public VendorRepository(VendorSpringRepository jpa) {
        this.jpa = jpa;
    }

    public VendorDocument save(VendorDocument doc) {
        if (doc.getId() == null || doc.getId().isBlank()) {
            doc.setId(IdGenerator.newId());
        }
        doc.setUpdatedAt(Instant.now());
        return jpa.save(doc);
    }

    public Optional<VendorDocument> findById(String id) {
        if (!IdGenerator.isValidId(id)) {
            return Optional.empty();
        }
        return jpa.findById(id);
    }

    public List<VendorDocument> findAll(int skip, int limit) {
        return jpa.findAll(PageRequest.of(skip / Math.max(limit, 1), limit)).getContent();
    }

    public void deleteById(String id) {
        if (IdGenerator.isValidId(id)) {
            jpa.deleteById(id);
        }
    }

    @Transactional
    public void incrementTechnicianCount(String vendorId, int delta) {
        jpa.findById(vendorId).ifPresent(v -> {
            v.setTechnicianCount(v.getTechnicianCount() + delta);
            v.setUpdatedAt(Instant.now());
            jpa.save(v);
        });
    }

    @Transactional
    public void incrementLeadCount(String vendorId, int delta) {
        jpa.findById(vendorId).ifPresent(v -> {
            v.setLeadCount(v.getLeadCount() + delta);
            v.setUpdatedAt(Instant.now());
            jpa.save(v);
        });
    }
}
