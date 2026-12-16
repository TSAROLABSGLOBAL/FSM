package com.wfm.integrated.scheduling.repository;

import com.wfm.integrated.scheduling.domain.SchedulingConfigDocument;
import org.springframework.stereotype.Repository;

@Repository
public class SchedulingConfigRepository {

    private final SchedulingConfigSpringRepository jpa;

    public SchedulingConfigRepository(SchedulingConfigSpringRepository jpa) {
        this.jpa = jpa;
    }

    public SchedulingConfigDocument getOrDefault() {
        return jpa.findById("singleton").orElseGet(this::defaultConfig);
    }

    public SchedulingConfigDocument save(SchedulingConfigDocument doc) {
        doc.setId("singleton");
        return jpa.save(doc);
    }

    private SchedulingConfigDocument defaultConfig() {
        SchedulingConfigDocument doc = new SchedulingConfigDocument();
        doc.setWeights(new java.util.LinkedHashMap<>(java.util.Map.of("skill", 0.5, "travel", 0.3, "workload", 0.2)));
        doc.setAvgSpeedKmh(40.0);
        doc.setSlaHoursByPriority(new java.util.LinkedHashMap<>(java.util.Map.of(
                "critical", 4, "emergency", 4, "high", 8, "medium", 24, "low", 48)));
        return doc;
    }
}
