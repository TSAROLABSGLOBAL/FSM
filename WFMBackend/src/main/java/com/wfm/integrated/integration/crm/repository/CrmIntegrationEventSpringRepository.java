package com.wfm.integrated.integration.crm.repository;

import com.wfm.integrated.integration.crm.domain.CrmIntegrationEventDocument;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

interface CrmIntegrationEventSpringRepository extends JpaRepository<CrmIntegrationEventDocument, String> {

    List<CrmIntegrationEventDocument> findByCrmOrderIdOrderByCreatedAtDesc(String crmOrderId);
}
