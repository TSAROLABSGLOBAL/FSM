package com.wfm.inventorystub.repository;

import com.wfm.inventorystub.domain.ResourceEntity;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface ResourceRepository extends JpaRepository<ResourceEntity, String> {

    /** All resources currently assigned to the given place id. */
    List<ResourceEntity> findByPlace(String place);

    long countByPlace(String place);
}
