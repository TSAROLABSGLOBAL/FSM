package com.wfm.inventorystub.repository;

import com.wfm.inventorystub.domain.ResourceReservationEntity;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface ResourceReservationRepository extends JpaRepository<ResourceReservationEntity, String> {

    @Query("select r from ResourceReservationEntity r join r.resourceIds rid where rid = :resourceId")
    List<ResourceReservationEntity> findByResourceId(@Param("resourceId") String resourceId);
}
