package com.wfm.integrated.scheduling.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.HashMap;
import java.util.Map;
import lombok.Data;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Data
@Entity
@Table(name = "scheduling_config")
public class SchedulingConfigDocument {

    @Id
    private String id = "singleton";

    @JdbcTypeCode(SqlTypes.JSON)
    private Map<String, Double> weights = new HashMap<>();

    @Column(name = "avg_speed_kmh")
    private double avgSpeedKmh = 40.0;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "sla_hours_by_priority")
    private Map<String, Integer> slaHoursByPriority = new HashMap<>();
}
