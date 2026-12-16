package com.wfm.integrated.integration.crm.repository;

import com.wfm.integrated.integration.crm.domain.CrmTroubleTicketLinkDocument;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CrmTroubleTicketLinkSpringRepository
        extends JpaRepository<CrmTroubleTicketLinkDocument, String> {

    Optional<CrmTroubleTicketLinkDocument> findByTicketId(String ticketId);

    Optional<CrmTroubleTicketLinkDocument> findByCrmTicketId(String crmTicketId);

    Optional<CrmTroubleTicketLinkDocument> findByExternalId(String externalId);

    Optional<CrmTroubleTicketLinkDocument> findByWorkOrderId(String workOrderId);
}
