package com.wfm.integrated.vendor.repository;

import com.wfm.integrated.vendor.domain.VendorDocument;
import org.springframework.data.jpa.repository.JpaRepository;

public interface VendorSpringRepository extends JpaRepository<VendorDocument, String> {}
