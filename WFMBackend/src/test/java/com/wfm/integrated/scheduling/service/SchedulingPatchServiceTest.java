package com.wfm.integrated.scheduling.service;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.wfm.integrated.common.exception.BusinessRuleViolationException;
import com.wfm.integrated.scheduling.domain.AppointmentDocument;
import com.wfm.integrated.scheduling.domain.SchedulingConfigDocument;
import com.wfm.integrated.scheduling.repository.AppointmentRepository;
import com.wfm.integrated.scheduling.repository.SchedulingConfigRepository;
import com.wfm.integrated.vendor.repository.TechnicianRepository;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class SchedulingPatchServiceTest {

    @Mock
    private AppointmentRepository appointmentRepository;

    @Mock
    private SchedulingConfigRepository configRepository;

    @Mock
    private TechnicianRepository technicianRepository;

    @Mock
    private SlaDeadlineService slaDeadlineService;

    private SchedulingService schedulingService;

    @BeforeEach
    void setUp() {
        lenient().when(slaDeadlineService.configuredHours()).thenReturn(Map.of("medium", 24));
        schedulingService =
                new SchedulingService(
                        appointmentRepository, configRepository, technicianRepository, null, slaDeadlineService);
    }

    @Test
    void patchAppointment_requiresFields() {
        assertThatThrownBy(() -> schedulingService.patchAppointment("a1", Map.of(), "user1"))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("No fields to update");
    }

    @Test
    void patchAppointment_failsWhenNotScheduled() {
        AppointmentDocument appt = new AppointmentDocument();
        appt.setState("CANCELLED");
        when(appointmentRepository.findById("a1")).thenReturn(Optional.of(appt));

        assertThatThrownBy(
                        () ->
                                schedulingService.patchAppointment(
                                        "a1", Map.of("durationMinutes", 90), "user1"))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("cannot be updated");

        verify(technicianRepository, never()).removeCalendarEntry(any(), any(), any());
    }

    @Test
    void patchAppointment_failsWhenCalendarRemoveFails() {
        AppointmentDocument appt = new AppointmentDocument();
        appt.setId("a1");
        appt.setState("SCHEDULED");
        appt.setAssignedTechnicianId("tech1");
        appt.setWindow(Map.of("start", "2026-06-01T10:00:00Z", "end", "2026-06-01T18:00:00Z"));
        appt.setDurationMinutes(60);
        when(appointmentRepository.findById("a1")).thenReturn(Optional.of(appt));
        when(technicianRepository.removeCalendarEntry(eq("tech1"), any(), any())).thenReturn(false);

        assertThatThrownBy(
                        () ->
                                schedulingService.patchAppointment(
                                        "a1", Map.of("durationMinutes", 90), "user1"))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("Could not remove existing calendar");
    }
}
