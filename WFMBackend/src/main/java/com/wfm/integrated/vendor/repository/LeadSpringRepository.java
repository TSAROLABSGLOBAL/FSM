package com.wfm.integrated.vendor.repository;

import com.wfm.integrated.vendor.domain.LeadDocument;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface LeadSpringRepository extends JpaRepository<LeadDocument, String> {

    List<LeadDocument> findByVendorId(String vendorId);

    @Query(
            value = "SELECT * FROM leads WHERE managed_technicians @> to_jsonb(ARRAY[CAST(:technicianId AS text)])",
            nativeQuery = true)
    Optional<LeadDocument> findByManagedTechnician(@Param("technicianId") String technicianId);
}
