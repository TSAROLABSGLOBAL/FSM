package com.wfm.integrated.agent.repository;

import com.wfm.integrated.agent.domain.SchedulingTelemetryDocument;
import com.wfm.integrated.common.util.IdGenerator;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SchedulingTelemetryRepository extends JpaRepository<SchedulingTelemetryDocument, String> {

    default SchedulingTelemetryDocument saveNew(SchedulingTelemetryDocument doc) {
        if (doc.getId() == null) {
            doc.setId(IdGenerator.newId());
        }
        return save(doc);
    }
}
