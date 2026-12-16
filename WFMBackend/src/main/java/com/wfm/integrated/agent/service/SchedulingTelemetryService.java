package com.wfm.integrated.agent.service;

import com.wfm.integrated.agent.domain.SchedulingTelemetryDocument;
import com.wfm.integrated.agent.repository.SchedulingTelemetryRepository;
import com.wfm.integrated.security.SecuritySupport;
import java.util.Map;
import org.springframework.stereotype.Service;

@Service
public class SchedulingTelemetryService {

    private final SchedulingTelemetryRepository repository;

    public SchedulingTelemetryService(SchedulingTelemetryRepository repository) {
        this.repository = repository;
    }

    public void capture(String entityType, String entityId, Map<String, Object> features) {
        SchedulingTelemetryDocument doc = new SchedulingTelemetryDocument();
        doc.setTenantId(SecuritySupport.tenantId());
        doc.setEntityType(entityType);
        doc.setEntityId(entityId);
        doc.setFeatures(features);
        repository.saveNew(doc);
    }
}
