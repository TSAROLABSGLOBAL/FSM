package com.wfm.integrated.order.repository;

import com.wfm.integrated.order.domain.OrderDocument;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface OrderSpringRepository extends JpaRepository<OrderDocument, String>, JpaSpecificationExecutor<OrderDocument> {

    Optional<OrderDocument> findByExternalId(String externalId);
}
