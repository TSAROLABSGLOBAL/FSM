package com.wfm.integrated.scheduler.repository;

import com.wfm.integrated.common.util.IdGenerator;
import com.wfm.integrated.scheduler.domain.JobDocument;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;

@Repository
public class JobRepository {

    private final JobSpringRepository jpa;

    public JobRepository(JobSpringRepository jpa) {
        this.jpa = jpa;
    }

    public JobDocument save(JobDocument doc) {
        if (doc.getId() == null || doc.getId().isBlank()) {
            doc.setId(IdGenerator.newId());
        }
        return jpa.save(doc);
    }

    public Optional<JobDocument> findByIdAndTenant(String id, String tenantId) {
        if (IdGenerator.isValidId(id)) {
            Optional<JobDocument> byId = jpa.findById(id);
            if (byId.isPresent() && tenantId.equals(byId.get().getTenantId())) {
                return byId;
            }
        }
        return jpa.findByIdAndTenantId(id, tenantId);
    }

    public List<JobDocument> findByTenant(String tenantId, int skip, int limit) {
        return jpa.findByTenantId(tenantId, PageRequest.of(skip / Math.max(limit, 1), limit));
    }

    public void deleteById(String id) {
        if (IdGenerator.isValidId(id)) {
            jpa.deleteById(id);
        }
    }
}
