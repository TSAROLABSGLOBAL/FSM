package com.wfm.integrated.scheduling.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.offset;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import com.wfm.integrated.process.domain.TaskInstanceDocument;
import com.wfm.integrated.process.repository.TaskInstanceRepository;
import com.wfm.integrated.vendor.domain.TechnicianDocument;
import com.wfm.integrated.vendor.repository.TechnicianRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Pageable;

@ExtendWith(MockitoExtension.class)
class SchedulingAnalyticsServiceTest {

    @Mock TaskInstanceRepository taskRepository;
    @Mock TechnicianRepository technicianRepository;

    SchedulingAnalyticsService service;

    private static final Instant FROM = Instant.parse("2026-05-14T00:00:00Z");
    private static final Instant TO = Instant.parse("2026-06-13T23:59:59Z");
    private static final String TENANT = "default";

    @BeforeEach
    void setUp() {
        service = new SchedulingAnalyticsService(taskRepository, technicianRepository);
    }

    @Test
    void computeKpis_slaCompliance_allOnTime() {
        Instant deadline = Instant.parse("2026-06-01T12:00:00Z");
        Instant finish = deadline.minusSeconds(600);
        when(taskRepository.findByTenantIdAndStatus(eq(TENANT), eq("completed"), any(Pageable.class)))
                .thenReturn(List.of(completedTask(finish, deadline), completedTask(finish, deadline)));
        when(technicianRepository.findActive()).thenReturn(List.of());
        when(taskRepository.findByTenantId(eq(TENANT), any(Pageable.class))).thenReturn(List.of());
        when(taskRepository.findUnassigned(TENANT)).thenReturn(List.of());

        var result = service.computeKpis(FROM, TO, TENANT);

        assertThat(result.slaCompliancePct()).isEqualTo(100.0);
    }

    @Test
    void computeKpis_slaCompliance_oneLateMeansPartialCompliance() {
        Instant deadline = Instant.parse("2026-06-01T12:00:00Z");
        TaskInstanceDocument onTime1 = completedTask(deadline.minusSeconds(300), deadline);
        TaskInstanceDocument onTime2 = completedTask(deadline.minusSeconds(60), deadline);
        TaskInstanceDocument late = completedTask(deadline.plusSeconds(300), deadline);
        when(taskRepository.findByTenantIdAndStatus(eq(TENANT), eq("completed"), any(Pageable.class)))
                .thenReturn(List.of(onTime1, onTime2, late));
        when(technicianRepository.findActive()).thenReturn(List.of());
        when(taskRepository.findByTenantId(eq(TENANT), any(Pageable.class))).thenReturn(List.of());
        when(taskRepository.findUnassigned(TENANT)).thenReturn(List.of());

        var result = service.computeKpis(FROM, TO, TENANT);

        assertThat(result.slaCompliancePct()).isCloseTo(66.7, offset(0.1));
    }

    @Test
    void computeKpis_slaCompliance_noTasksWithDeadline_returns100() {
        TaskInstanceDocument noDeadline = new TaskInstanceDocument();
        noDeadline.setActualEnd(Instant.parse("2026-06-01T10:00:00Z"));
        // scheduledEnd is null — should be excluded from denominator
        when(taskRepository.findByTenantIdAndStatus(eq(TENANT), eq("completed"), any(Pageable.class)))
                .thenReturn(List.of(noDeadline));
        when(technicianRepository.findActive()).thenReturn(List.of());
        when(taskRepository.findByTenantId(eq(TENANT), any(Pageable.class))).thenReturn(List.of());
        when(taskRepository.findUnassigned(TENANT)).thenReturn(List.of());

        var result = service.computeKpis(FROM, TO, TENANT);

        assertThat(result.slaCompliancePct()).isEqualTo(100.0);
    }

    @Test
    void computeKpis_technicianUtilization_averaging() {
        TechnicianDocument techA = tech("a", 2, 4); // 50%
        TechnicianDocument techB = tech("b", 3, 3); // 100%
        when(technicianRepository.findActive()).thenReturn(List.of(techA, techB));
        when(taskRepository.findByTenantIdAndStatus(eq(TENANT), eq("completed"), any(Pageable.class)))
                .thenReturn(List.of());
        when(taskRepository.findByTenantId(eq(TENANT), any(Pageable.class))).thenReturn(List.of());
        when(taskRepository.findUnassigned(TENANT)).thenReturn(List.of());

        var result = service.computeKpis(FROM, TO, TENANT);

        assertThat(result.technicianUtilizationPct()).isEqualTo(75.0);
    }

    @Test
    void computeKpis_mttr_computedCorrectly() {
        Instant start = Instant.parse("2026-06-01T08:00:00Z");
        Instant end = start.plusSeconds(7200); // 2 hours
        TaskInstanceDocument task = completedTask(end, end.plusSeconds(3600));
        task.setActualStart(start);
        when(taskRepository.findByTenantIdAndStatus(eq(TENANT), eq("completed"), any(Pageable.class)))
                .thenReturn(List.of(task));
        when(technicianRepository.findActive()).thenReturn(List.of());
        when(taskRepository.findByTenantId(eq(TENANT), any(Pageable.class))).thenReturn(List.of());
        when(taskRepository.findUnassigned(TENANT)).thenReturn(List.of());

        var result = service.computeKpis(FROM, TO, TENANT);

        assertThat(result.mttrHours()).isCloseTo(2.0, offset(0.01));
    }

    @Test
    void computeKpis_pendingByPriority_grouped() {
        when(taskRepository.findByTenantIdAndStatus(eq(TENANT), eq("completed"), any(Pageable.class)))
                .thenReturn(List.of());
        when(technicianRepository.findActive()).thenReturn(List.of());
        when(taskRepository.findByTenantId(eq(TENANT), any(Pageable.class))).thenReturn(List.of());
        when(taskRepository.findUnassigned(TENANT)).thenReturn(
                List.of(pendingTask("high"), pendingTask("high"), pendingTask("critical")));

        var result = service.computeKpis(FROM, TO, TENANT);

        assertThat(result.pendingTasksByPriority()).containsEntry("high", 2L);
        assertThat(result.pendingTasksByPriority()).containsEntry("critical", 1L);
    }

    // --- Helpers ---

    private TaskInstanceDocument completedTask(Instant actualEnd, Instant scheduledEnd) {
        TaskInstanceDocument t = new TaskInstanceDocument();
        t.setStatus("completed");
        t.setActualEnd(actualEnd);
        t.setScheduledEnd(scheduledEnd);
        return t;
    }

    private TaskInstanceDocument pendingTask(String priority) {
        TaskInstanceDocument t = new TaskInstanceDocument();
        t.setStatus("pending");
        t.setPriority(priority);
        return t;
    }

    private TechnicianDocument tech(String id, int current, int max) {
        TechnicianDocument t = new TechnicianDocument();
        t.setId(id);
        t.setCurrentTaskCount(current);
        t.setMaxConcurrentTasks(max);
        t.setSkills(new ArrayList<>());
        return t;
    }
}
