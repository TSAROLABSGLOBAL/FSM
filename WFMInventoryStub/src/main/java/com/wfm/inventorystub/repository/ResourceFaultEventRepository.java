package com.wfm.inventorystub.repository;

import com.wfm.inventorystub.domain.ResourceFaultEventEntity;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface ResourceFaultEventRepository extends JpaRepository<ResourceFaultEventEntity, String> {

    /** Timeline for one resource, newest first. */
    List<ResourceFaultEventEntity> findByResourceIdOrderByOccurredAtDesc(String resourceId);

    long countByResourceId(String resourceId);
}
