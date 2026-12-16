package com.wfm.integrated.vendor.repository;

import com.wfm.integrated.vendor.domain.TechnicianDocument;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TechnicianSpringRepository extends JpaRepository<TechnicianDocument, String> {

    Optional<TechnicianDocument> findByEmailIgnoreCaseAndStatus(String email, String status);

    Optional<TechnicianDocument> findFirstByEmailIgnoreCase(String email);

    java.util.List<TechnicianDocument> findByVendorId(String vendorId);

    java.util.List<TechnicianDocument> findByStatus(String status);
}
