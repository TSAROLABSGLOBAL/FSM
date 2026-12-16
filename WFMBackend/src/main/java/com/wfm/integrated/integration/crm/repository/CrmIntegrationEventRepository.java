package com.wfm.integrated.integration.crm.repository;

import com.wfm.integrated.common.util.IdGenerator;
import com.wfm.integrated.integration.crm.domain.CrmIntegrationEventDocument;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Repository;

@Repository
public class CrmIntegrationEventRepository {

    private final CrmIntegrationEventSpringRepository jpa;

    public CrmIntegrationEventRepository(CrmIntegrationEventSpringRepository jpa) {
        this.jpa = jpa;
    }

    public CrmIntegrationEventDocument record(
            String direction,
            String eventType,
            String crmOrderId,
            String workOrderId,
            String correlationId,
            Map<String, Object> payload) {
        CrmIntegrationEventDocument doc = new CrmIntegrationEventDocument();
        doc.setId(IdGenerator.newId());
        doc.setDirection(direction);
        doc.setEventType(eventType);
        doc.setCrmOrderId(crmOrderId);
        doc.setWorkOrderId(workOrderId);
        doc.setCorrelationId(correlationId);
        doc.setPayload(payload != null ? payload : Map.of());
        doc.setCreatedAt(Instant.now());
        return jpa.save(doc);
    }

    public List<CrmIntegrationEventDocument> findByCrmOrderId(String crmOrderId) {
        if (crmOrderId == null || crmOrderId.isBlank()) {
            return jpa.findAll();
        }
        return jpa.findByCrmOrderIdOrderByCreatedAtDesc(crmOrderId);
    }
}
