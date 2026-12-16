package com.wfm.integrated.scheduler.repository;

import com.wfm.integrated.common.util.IdGenerator;
import com.wfm.integrated.scheduler.domain.AnalystDocument;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;

@Repository
public class AnalystRepository {

    private final AnalystSpringRepository jpa;

    public AnalystRepository(AnalystSpringRepository jpa) {
        this.jpa = jpa;
    }

    public AnalystDocument save(AnalystDocument doc) {
        if (doc.getId() == null || doc.getId().isBlank()) {
            doc.setId(IdGenerator.newId());
        }
        return jpa.save(doc);
    }

    public Optional<AnalystDocument> findByIdAndTenant(String id, String tenantId) {
        if (!IdGenerator.isValidId(id)) {
            return Optional.empty();
        }
        return jpa.findById(id).filter(a -> tenantId.equals(a.getTenantId()));
    }

    public Optional<AnalystDocument> findByEmailAndTenant(String email, String tenantId) {
        return jpa.findByEmailAndTenantId(email, tenantId);
    }

    public List<AnalystDocument> findByTenant(String tenantId, int skip, int limit) {
        return jpa.findByTenantId(tenantId, PageRequest.of(skip / Math.max(limit, 1), limit));
    }

    public void deleteById(String id) {
        if (IdGenerator.isValidId(id)) {
            jpa.deleteById(id);
        }
    }
}
