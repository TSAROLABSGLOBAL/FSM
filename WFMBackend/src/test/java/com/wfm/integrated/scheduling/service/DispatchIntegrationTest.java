package com.wfm.integrated.scheduling.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.wfm.integrated.process.domain.TaskInstanceDocument;
import com.wfm.integrated.process.repository.TaskInstanceRepository;
import com.wfm.integrated.process.service.ProcessService;
import com.wfm.integrated.testsupport.PostgresIntegrationTest;
import com.wfm.integrated.vendor.domain.TechnicianDocument;
import com.wfm.integrated.vendor.domain.VendorDocument;
import com.wfm.integrated.vendor.repository.TechnicianRepository;
import com.wfm.integrated.vendor.repository.VendorSpringRepository;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@ActiveProfiles("test")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional
@org.springframework.test.annotation.DirtiesContext(classMode = org.springframework.test.annotation.DirtiesContext.ClassMode.AFTER_CLASS)
class DispatchIntegrationTest extends PostgresIntegrationTest {

    private static final String TENANT = "default";
    private static final double CHICAGO_LAT = 41.8781;
    private static final double CHICAGO_LON = -87.6298;

    @Autowired
    private BatchDispatchService batchDispatchService;

    @Autowired
    private ProcessService processService;

    @Autowired
    private TaskInstanceRepository taskRepository;

    @Autowired
    private TechnicianRepository technicianRepository;

    @Autowired
    private VendorSpringRepository vendorRepository;

    private String vendorId;

    @BeforeEach
    void seedDispatchFixtures() {
        VendorDocument vendor = new VendorDocument();
        vendor.setId("vendor-dispatch-it");
        vendor.setTenantId(TENANT);
        vendor.setName("Dispatch IT Vendor");
        vendor.setStatus("active");
        vendorRepository.save(vendor);
        vendorId = vendor.getId();

        technicianRepository.save(nearTech("tech-near-it", 41.885, -87.635));
        technicianRepository.save(farTech("tech-far-it", 41.70, -87.40));
    }

    @Test
    void optimizeDryRun_picksNearestSkilledTechnician() {
        TaskInstanceDocument task = unassignedTask("task-near-it");
        taskRepository.save(task);

        var result = batchDispatchService.optimize(List.of(task.getId()), true, TENANT);

        assertThat(result.assignments()).hasSize(1);
        assertThat(result.assignments().get(0).technicianId()).isEqualTo("tech-near-it");
        assertThat(result.unassignableTaskIds()).isEmpty();
    }

    @Test
    void optimizeExecute_persistsAssignmentAndScore() {
        TaskInstanceDocument task = unassignedTask("task-exec-it");
        taskRepository.save(task);

        var result = batchDispatchService.optimize(List.of(task.getId()), false, TENANT);

        assertThat(result.assignments()).hasSize(1);
        TaskInstanceDocument saved = taskRepository.findById(task.getId()).orElseThrow();
        assertThat(saved.getAssignedTechnicianId()).isEqualTo("tech-near-it");
        assertThat(saved.getAssignmentScore()).isNotNull();
        assertThat(saved.getTravelTimeMinutes()).isNotNull();
    }

    @Test
    void smartAutoAssign_rejectsTechnicianBeyond12Km() {
        technicianRepository.findAllDocuments().forEach(t -> technicianRepository.deleteById(t.getId()));
        technicianRepository.save(farTech("tech-far-only", 41.70, -87.40));

        TaskInstanceDocument task = unassignedTask("task-radius-it");
        taskRepository.save(task);

        boolean assigned = processService.smartAutoAssign(task.getId(), TENANT);

        assertThat(assigned).isFalse();
        TaskInstanceDocument saved = taskRepository.findById(task.getId()).orElseThrow();
        assertThat(saved.getAssignedTechnicianId()).isNull();
    }

    private TechnicianDocument nearTech(String id, double lat, double lon) {
        TechnicianDocument t = baseTech(id);
        t.setLocation(Map.of("lat", lat, "lng", lon));
        return t;
    }

    private TechnicianDocument farTech(String id, double lat, double lon) {
        TechnicianDocument t = baseTech(id);
        t.setLocation(Map.of("lat", lat, "lng", lon));
        return t;
    }

    private TechnicianDocument baseTech(String id) {
        TechnicianDocument t = new TechnicianDocument();
        t.setId(id);
        t.setTenantId(TENANT);
        t.setVendorId(vendorId);
        t.setName("Tech " + id);
        t.setEmail(id + "@dispatch-it.test");
        t.setStatus("active");
        t.setSkills(List.of("Fiber"));
        t.setMaxConcurrentTasks(3);
        t.setCurrentTaskCount(0);
        t.setCalendar(List.of());
        return t;
    }

    private TaskInstanceDocument unassignedTask(String id) {
        TaskInstanceDocument task = new TaskInstanceDocument();
        task.setId(id);
        task.setTenantId(TENANT);
        task.setName("Integration " + id);
        task.setStatus("pending");
        task.setPriority("high");
        task.setRequiredSkills(List.of("Fiber"));
        task.setEstimatedDurationMinutes(60);
        task.setScheduledStart(Instant.parse("2026-06-13T10:00:00Z"));
        task.setLocation(Map.of("lat", CHICAGO_LAT, "lon", CHICAGO_LON));
        return task;
    }
}
