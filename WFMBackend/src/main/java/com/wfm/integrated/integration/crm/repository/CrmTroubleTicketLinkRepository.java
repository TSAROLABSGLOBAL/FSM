package com.wfm.integrated.integration.crm.repository;

import com.wfm.integrated.common.util.IdGenerator;
import com.wfm.integrated.integration.crm.domain.CrmTroubleTicketLinkDocument;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

@Repository
public class CrmTroubleTicketLinkRepository {

    private final CrmTroubleTicketLinkSpringRepository jpa;

    public CrmTroubleTicketLinkRepository(CrmTroubleTicketLinkSpringRepository jpa) {
        this.jpa = jpa;
    }

    public Optional<CrmTroubleTicketLinkDocument> findByTicketId(String ticketId) {
        return jpa.findByTicketId(ticketId);
    }

    public Optional<CrmTroubleTicketLinkDocument> findByCrmTicketId(String crmTicketId) {
        return jpa.findByCrmTicketId(crmTicketId);
    }

    public Optional<CrmTroubleTicketLinkDocument> findByExternalId(String externalId) {
        return jpa.findByExternalId(externalId);
    }

    public Optional<CrmTroubleTicketLinkDocument> findByWorkOrderId(String workOrderId) {
        return jpa.findByWorkOrderId(workOrderId);
    }

    public List<CrmTroubleTicketLinkDocument> findAll() {
        return jpa.findAll();
    }

    public CrmTroubleTicketLinkDocument save(CrmTroubleTicketLinkDocument doc) {
        Instant now = Instant.now();
        if (doc.getId() == null || doc.getId().isBlank()) {
            doc.setId(IdGenerator.newId());
        }
        if (doc.getCreatedAt() == null) {
            doc.setCreatedAt(now);
        }
        doc.setLastUpdate(now);
        return jpa.save(doc);
    }
}
