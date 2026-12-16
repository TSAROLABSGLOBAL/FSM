package com.wfm.integrated.integration.crm.repository;

import com.wfm.integrated.integration.crm.domain.CrmWorkOrderLinkDocument;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

interface CrmWorkOrderLinkSpringRepository extends JpaRepository<CrmWorkOrderLinkDocument, String> {

    Optional<CrmWorkOrderLinkDocument> findByCrmOrderId(String crmOrderId);

    Optional<CrmWorkOrderLinkDocument> findByTmfExternalId(String tmfExternalId);

    Optional<CrmWorkOrderLinkDocument> findByWorkOrderId(String workOrderId);
}
