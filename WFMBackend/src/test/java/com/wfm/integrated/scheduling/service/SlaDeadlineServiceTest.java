package com.wfm.integrated.scheduling.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.wfm.integrated.scheduling.domain.SchedulingConfigDocument;
import com.wfm.integrated.scheduling.repository.SchedulingConfigRepository;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class SlaDeadlineServiceTest {

    @Mock
    private SchedulingConfigRepository configRepository;

    private SlaDeadlineService service;

    @BeforeEach
    void setUp() {
        SchedulingConfigDocument cfg = new SchedulingConfigDocument();
        cfg.setSlaHoursByPriority(Map.of("critical", 4, "high", 8, "medium", 24, "low", 48));
        when(configRepository.getOrDefault()).thenReturn(cfg);
        service = new SlaDeadlineService(configRepository);
    }

    @Test
    void hoursForPriority_usesConfiguredValues() {
        assertThat(service.hoursForPriority("critical")).isEqualTo(4);
        assertThat(service.hoursForPriority("HIGH")).isEqualTo(8);
        assertThat(service.hoursForPriority("low")).isEqualTo(48);
    }

    @Test
    void computeDeadline_addsHoursFromStart() {
        Instant start = Instant.parse("2026-06-13T10:00:00Z");
        Instant deadline = service.computeDeadline("high", start);
        assertThat(deadline).isEqualTo(start.plusSeconds(8 * 3600L));
    }
}
