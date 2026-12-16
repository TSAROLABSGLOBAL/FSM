package com.wfm.integrated.scheduling.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.wfm.integrated.common.exception.ResourceNotFoundException;
import com.wfm.integrated.scheduling.domain.AppointmentDocument;
import com.wfm.integrated.scheduling.domain.SchedulingConfigDocument;
import com.wfm.integrated.scheduling.repository.AppointmentRepository;
import com.wfm.integrated.scheduling.repository.SchedulingConfigRepository;
import com.wfm.integrated.vendor.domain.TechnicianDocument;
import com.wfm.integrated.vendor.repository.TechnicianRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class SchedulingServiceTest {

    @Mock
    private AppointmentRepository appointmentRepository;

    @Mock
    private SchedulingConfigRepository configRepository;

    @Mock
    private TechnicianRepository technicianRepository;

    @Mock
    private SlaDeadlineService slaDeadlineService;

    private SchedulingService schedulingService;

    SchedulingConfigDocument defaultConfig;

    @BeforeEach
    void setUp() {
        lenient().when(slaDeadlineService.configuredHours()).thenReturn(Map.of("medium", 24, "high", 8));
        schedulingService =
                new SchedulingService(
                        appointmentRepository, configRepository, technicianRepository, null, slaDeadlineService);
        defaultConfig = new SchedulingConfigDocument();
        defaultConfig.setWeights(Map.of("skill", 0.5, "travel", 0.3, "workload", 0.2));
        defaultConfig.setAvgSpeedKmh(40.0);
        lenient().when(configRepository.getOrDefault()).thenReturn(defaultConfig);
    }

    @Test
    void createAppointment_returnsSuggestions() {
        Map<String, Object> body =
                Map.of(
                        "serviceLocation", Map.of("lat", 37.77, "lon", -122.42),
                        "window", Map.of("start", "2026-05-16T10:00:00Z", "end", "2026-05-16T12:00:00Z"),
                        "requiredSkills", List.of("Fiber"),
                        "durationMinutes", 60);

        TechnicianDocument tech = new TechnicianDocument();
        tech.setId("tech-1");
        tech.setName("Tech One");
        tech.setSkills(List.of("Fiber"));
        tech.setLocation(Map.of("lat", 37.78, "lng", -122.40));
        tech.setMaxConcurrentTasks(5);
        tech.setCurrentTaskCount(0);

        when(appointmentRepository.save(any())).thenAnswer(
                inv -> {
                    AppointmentDocument d = inv.getArgument(0);
                    d.setId("appt-1");
                    return d;
                });
        when(technicianRepository.findActiveBySkills(List.of("Fiber"))).thenReturn(List.of(tech));
        when(technicianRepository.calendarFor("tech-1")).thenReturn(List.of());

        Map<String, Object> result = schedulingService.createAppointment(body, "mgr", 5);
        assertThat(result.get("appointmentId")).isEqualTo("appt-1");
        assertThat((List<?>) result.get("suggestions")).isNotEmpty();
    }

    @Test
    void getSchedulingConfig_defaults() {
        Map<String, Object> cfg = schedulingService.getSchedulingConfig();
        assertThat(cfg).containsKey("weights");
        assertThat(cfg).containsKey("avgSpeedKmh");
    }

    @Test
    void listAppointments_noState_returnsScheduled() {
        AppointmentDocument appt = new AppointmentDocument();
        appt.setId("a1");
        when(appointmentRepository.findByState("SCHEDULED", 500)).thenReturn(List.of(appt));

        List<AppointmentDocument> result = schedulingService.listAppointments(null, null, 500);

        assertThat(result).hasSize(1).extracting(AppointmentDocument::getId).containsExactly("a1");
    }

    @Test
    void listAppointments_withStatesList_usesMultiStateQuery() {
        when(appointmentRepository.findByStates(List.of("PENDING", "SCHEDULED"), 10)).thenReturn(List.of());

        schedulingService.listAppointments(null, List.of("PENDING", "SCHEDULED"), 10);

        verify(appointmentRepository).findByStates(List.of("PENDING", "SCHEDULED"), 10);
    }

    @Test
    void getSuggestions_appointmentNotFound_throwsResourceNotFoundException() {
        when(appointmentRepository.findById("missing")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> schedulingService.getSuggestions("missing", 5))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("Appointment not found");
    }

    @Test
    void listTechnicians_noSkills_returnsAllActive() {
        TechnicianDocument t = makeTech("t1", "Alice", List.of("Fiber"));
        when(technicianRepository.findActive()).thenReturn(List.of(t));

        List<Map<String, Object>> result = schedulingService.listTechnicians(null);

        assertThat(result).hasSize(1);
        assertThat(result.get(0).get("id")).isEqualTo("t1");
    }

    @Test
    void listTechnicians_withSkills_usesFilteredQuery() {
        TechnicianDocument t = makeTech("t2", "Bob", List.of("Fiber", "5G"));
        when(technicianRepository.findActiveBySkills(List.of("Fiber"))).thenReturn(List.of(t));

        List<Map<String, Object>> result = schedulingService.listTechnicians(List.of("Fiber"));

        assertThat(result).hasSize(1);
    }

    @Test
    void updateSchedulingConfig_updatesWeightsAndSpeed() {
        lenient().when(configRepository.save(any())).thenReturn(defaultConfig);

        Map<String, Object> body = Map.of(
                "weights", Map.of("skill", 0.6, "travel", 0.3, "workload", 0.1),
                "avgSpeedKmh", 50.0);

        schedulingService.updateSchedulingConfig(body);

        verify(configRepository).save(any());
    }

    // --- helpers ---

    private TechnicianDocument makeTech(String id, String name, List<String> skills) {
        TechnicianDocument t = new TechnicianDocument();
        t.setId(id);
        t.setName(name);
        t.setSkills(new ArrayList<>(skills));
        t.setLocation(Map.of("lat", 37.77, "lng", -122.42));
        t.setCurrentTaskCount(0);
        t.setMaxConcurrentTasks(3);
        return t;
    }
}
