package com.wfm.integrated.scheduler.repository;

import com.wfm.integrated.scheduler.domain.JobDocument;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JobSpringRepository extends JpaRepository<JobDocument, String> {

    Optional<JobDocument> findByIdAndTenantId(String id, String tenantId);

    List<JobDocument> findByTenantId(String tenantId, Pageable pageable);
}
