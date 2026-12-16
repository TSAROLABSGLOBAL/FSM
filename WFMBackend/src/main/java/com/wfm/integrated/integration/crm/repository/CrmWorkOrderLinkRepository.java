package com.wfm.integrated.integration.crm.repository;

import com.wfm.integrated.common.util.IdGenerator;
import com.wfm.integrated.integration.crm.domain.CrmWorkOrderLinkDocument;
import java.time.Instant;
import java.util.Optional;
import org.springframework.stereotype.Repository;

@Repository
public class CrmWorkOrderLinkRepository {

    private final CrmWorkOrderLinkSpringRepository jpa;

    public CrmWorkOrderLinkRepository(CrmWorkOrderLinkSpringRepository jpa) {
        this.jpa = jpa;
    }

    public Optional<CrmWorkOrderLinkDocument> findByCrmOrderId(String crmOrderId) {
        return jpa.findByCrmOrderId(crmOrderId);
    }

    public Optional<CrmWorkOrderLinkDocument> findByTmfExternalId(String externalId) {
        return jpa.findByTmfExternalId(externalId);
    }

    public Optional<CrmWorkOrderLinkDocument> findByWorkOrderId(String workOrderId) {
        return jpa.findByWorkOrderId(workOrderId);
    }

    public CrmWorkOrderLinkDocument save(CrmWorkOrderLinkDocument doc) {
        if (doc.getId() == null || doc.getId().isBlank()) {
            doc.setId(IdGenerator.newId());
        }
        if (doc.getCreatedAt() == null) {
            doc.setCreatedAt(Instant.now());
        }
        return jpa.save(doc);
    }
}
