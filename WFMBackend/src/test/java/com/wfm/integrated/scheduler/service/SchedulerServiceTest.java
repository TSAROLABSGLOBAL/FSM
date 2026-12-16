package com.wfm.integrated.scheduler.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.wfm.integrated.common.exception.BusinessRuleViolationException;
import com.wfm.integrated.common.exception.ResourceNotFoundException;
import com.wfm.integrated.scheduler.domain.AnalystDocument;
import com.wfm.integrated.scheduler.domain.JobDocument;
import com.wfm.integrated.scheduler.engine.SchedulerEngine;
import com.wfm.integrated.scheduler.repository.AnalystRepository;
import com.wfm.integrated.scheduler.repository.JobRepository;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class SchedulerServiceTest {

    @Mock
    private JobRepository jobRepository;

    @Mock
    private AnalystRepository analystRepository;

    private SchedulerService schedulerService;

    @BeforeEach
    void setUp() {
        schedulerService = new SchedulerService(jobRepository, analystRepository, new SchedulerEngine());
    }

    @Test
    void createJob_requiresTasks() {
        JobDocument doc = new JobDocument();
        doc.setName("Job1");
        assertThatThrownBy(() -> schedulerService.createJob(doc, "default", "user1"))
                .isInstanceOf(BusinessRuleViolationException.class);
    }

    @Test
    void scheduleJob_skillBased_assignsBestAnalyst() {
        JobDocument job = new JobDocument();
        job.setId("job-1");
        job.setTasks(List.of("t1"));
        job.setSchedulingStrategy("skill_based");
        job.setSlaHours(24);

        AnalystDocument skilled = new AnalystDocument();
        skilled.setId("a1");
        skilled.setName("Skilled");
        skilled.setStatus("active");
        skilled.setCurrentJobCount(0);
        skilled.setMaxConcurrentJobs(10);
        skilled.setSkills(List.of("data_analysis"));

        when(jobRepository.findByIdAndTenant("job-1", "default")).thenReturn(Optional.of(job));
        when(analystRepository.findByTenant("default", 0, 100)).thenReturn(List.of(skilled));
        when(analystRepository.findByIdAndTenant("a1", "default")).thenReturn(Optional.of(skilled));
        when(jobRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(analystRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        var result = schedulerService.scheduleJob("job-1", "default");

        assertThat(result.get("status")).isEqualTo("scheduled");
        assertThat(result.get("analyst_id")).isEqualTo("a1");
        assertThat(result.get("confidence_score")).isNotNull();
        assertThat(job.getAssignedAnalyst()).isEqualTo("a1");
        assertThat(job.getScheduledStart()).isNotNull();
        assertThat(job.getScheduledEnd()).isNotNull();
        verify(analystRepository).save(skilled);
        assertThat(skilled.getCurrentJobCount()).isEqualTo(1);
    }

    @Test
    void scheduleJob_noSuitableAnalyst_throws() {
        JobDocument job = new JobDocument();
        job.setId("job-1");
        job.setTasks(List.of("t1"));

        AnalystDocument unskilled = new AnalystDocument();
        unskilled.setId("a2");
        unskilled.setStatus("active");
        unskilled.setCurrentJobCount(0);
        unskilled.setMaxConcurrentJobs(10);
        unskilled.setSkills(List.of());

        when(jobRepository.findByIdAndTenant("job-1", "default")).thenReturn(Optional.of(job));
        when(analystRepository.findByTenant("default", 0, 100)).thenReturn(List.of(unskilled));

        assertThatThrownBy(() -> schedulerService.scheduleJob("job-1", "default"))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("No suitable analyst");
    }

    @Test
    void createJob_withTasks_savesAndReturns() {
        JobDocument doc = new JobDocument();
        doc.setTasks(List.of("task-1"));
        doc.setName("Fiber Job");

        when(jobRepository.save(any())).thenAnswer(inv -> {
            JobDocument j = inv.getArgument(0);
            j.setId("job-saved");
            return j;
        });

        JobDocument result = schedulerService.createJob(doc, "t1", "u1");

        assertThat(result.getId()).isEqualTo("job-saved");
        assertThat(result.getTenantId()).isEqualTo("t1");
        assertThat(result.getStatus()).isEqualTo("pending");
        assertThat(result.getCreatedAt()).isNotNull();
    }

    @Test
    void getJob_found_returnsJob() {
        JobDocument job = new JobDocument();
        job.setId("j1");
        when(jobRepository.findByIdAndTenant("j1", "t1")).thenReturn(Optional.of(job));

        JobDocument result = schedulerService.getJob("j1", "t1");

        assertThat(result.getId()).isEqualTo("j1");
    }

    @Test
    void getJob_notFound_throws() {
        when(jobRepository.findByIdAndTenant(anyString(), anyString())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> schedulerService.getJob("missing", "t1"))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void listJobs_returnsResults() {
        when(jobRepository.findByTenant("t1", 0, 10)).thenReturn(List.of(new JobDocument()));

        List<JobDocument> results = schedulerService.listJobs("t1", 0, 10);

        assertThat(results).hasSize(1);
    }

    @Test
    void deleteJob_deletesById() {
        JobDocument job = new JobDocument();
        job.setId("j1");
        when(jobRepository.findByIdAndTenant("j1", "t1")).thenReturn(Optional.of(job));

        schedulerService.deleteJob("j1", "t1");

        verify(jobRepository).deleteById("j1");
    }

    @Test
    void createAnalyst_savesAnalyst() {
        AnalystDocument doc = new AnalystDocument();
        doc.setEmail("a@wfm.com");
        when(analystRepository.findByEmailAndTenant("a@wfm.com", "t1")).thenReturn(Optional.empty());
        when(analystRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        AnalystDocument result = schedulerService.createAnalyst(doc, "t1", "u1");

        assertThat(result.getTenantId()).isEqualTo("t1");
        assertThat(result.getCreatedAt()).isNotNull();
    }

    @Test
    void createAnalyst_duplicateEmail_throws() {
        AnalystDocument doc = new AnalystDocument();
        doc.setEmail("dup@wfm.com");
        when(analystRepository.findByEmailAndTenant("dup@wfm.com", "t1"))
                .thenReturn(Optional.of(new AnalystDocument()));

        assertThatThrownBy(() -> schedulerService.createAnalyst(doc, "t1", "u1"))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("email already exists");
    }

    @Test
    void getAnalyst_found_returnsAnalyst() {
        AnalystDocument analyst = new AnalystDocument();
        analyst.setId("a1");
        when(analystRepository.findByIdAndTenant("a1", "t1")).thenReturn(Optional.of(analyst));

        AnalystDocument result = schedulerService.getAnalyst("a1", "t1");

        assertThat(result.getId()).isEqualTo("a1");
    }

    @Test
    void listAnalysts_returnsResults() {
        when(analystRepository.findByTenant("t1", 0, 50)).thenReturn(List.of(new AnalystDocument()));

        List<AnalystDocument> results = schedulerService.listAnalysts("t1", 0, 50);

        assertThat(results).hasSize(1);
    }

    @Test
    void deleteAnalyst_deletesById() {
        AnalystDocument analyst = new AnalystDocument();
        analyst.setId("a1");
        when(analystRepository.findByIdAndTenant("a1", "t1")).thenReturn(Optional.of(analyst));

        schedulerService.deleteAnalyst("a1", "t1");

        verify(analystRepository).deleteById("a1");
    }

    @Test
    void updateJob_updatesFields() {
        JobDocument existing = new JobDocument();
        existing.setId("j1");
        existing.setName("Old Name");
        when(jobRepository.findByIdAndTenant("j1", "t1")).thenReturn(Optional.of(existing));
        when(jobRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        JobDocument patch = new JobDocument();
        patch.setName("New Name");
        patch.setPriority("high");

        JobDocument result = schedulerService.updateJob("j1", "t1", patch, "u1");

        assertThat(result.getName()).isEqualTo("New Name");
        assertThat(result.getPriority()).isEqualTo("high");
        assertThat(result.getUpdatedBy()).isEqualTo("u1");
    }

    @Test
    void orderJobsSummary_computesStatusCounts() {
        JobDocument assigned = new JobDocument();
        assigned.setStatus("completed");
        assigned.setOrderId("ord-1");
        assigned.setAssignedAnalyst("a1");

        JobDocument unassigned = new JobDocument();
        unassigned.setStatus("pending");
        unassigned.setOrderId("ord-1");

        JobDocument otherOrder = new JobDocument();
        otherOrder.setStatus("pending");
        otherOrder.setOrderId("ord-2");

        when(jobRepository.findByTenant("t1", 0, 1000))
                .thenReturn(List.of(assigned, unassigned, otherOrder));

        var result = schedulerService.orderJobsSummary("ord-1", "t1");

        assertThat(result.get("total_jobs")).isEqualTo(2);
        @SuppressWarnings("unchecked")
        var assignment = (java.util.Map<String, Object>) result.get("assignment");
        assertThat(assignment.get("assigned")).isEqualTo(1);
        assertThat(assignment.get("unassigned")).isEqualTo(1);
    }
}
