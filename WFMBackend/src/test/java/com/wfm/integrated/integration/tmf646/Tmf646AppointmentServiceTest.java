package com.wfm.integrated.integration.tmf646;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.wfm.integrated.common.exception.BusinessRuleViolationException;
import com.wfm.integrated.integration.crm.CrmAppointmentStatusSyncService;
import com.wfm.integrated.integration.crm.CrmToTmf697Translator;
import com.wfm.integrated.integration.crm.domain.CrmAppointmentLinkDocument;
import com.wfm.integrated.integration.crm.repository.CrmAppointmentLinkRepository;
import com.wfm.integrated.integration.tmf646.dto.Tmf646Dtos.Appointment;
import com.wfm.integrated.integration.tmf646.dto.Tmf646Dtos.RelatedPlace;
import com.wfm.integrated.integration.tmf646.dto.Tmf646Dtos.SearchTimeSlot;
import com.wfm.integrated.integration.tmf646.dto.Tmf646Dtos.TimePeriod;
import com.wfm.integrated.integration.tmf646.dto.Tmf646Dtos.TimeSlot;
import com.wfm.integrated.integration.tmf697.Tmf697WorkOrderService;
import com.wfm.integrated.integration.tmf697.dto.Tmf697Dtos.WorkOrder;
import com.wfm.integrated.scheduling.domain.AppointmentDocument;
import com.wfm.integrated.scheduling.repository.AppointmentRepository;
import com.wfm.integrated.scheduling.service.SchedulingService;
import com.wfm.integrated.vendor.domain.TechnicianDocument;
import com.wfm.integrated.vendor.repository.TechnicianRepository;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class Tmf646AppointmentServiceTest {

    @Mock
    SchedulingService schedulingService;

    @Mock
    AppointmentRepository appointmentRepository;

    @Mock
    TechnicianRepository technicianRepository;

    @Mock
    CrmAppointmentLinkRepository linkRepository;

    @Mock
    Tmf697WorkOrderService workOrderService;

    @Mock
    CrmToTmf697Translator crmTranslator;

    @Mock
    CrmAppointmentStatusSyncService appointmentStatusSyncService;

    Tmf646AppointmentService service;

    @BeforeEach
    void setUp() {
        service =
                new Tmf646AppointmentService(
                        schedulingService,
                        appointmentRepository,
                        technicianRepository,
                        linkRepository,
                        workOrderService,
                        crmTranslator,
                        appointmentStatusSyncService);
    }

    @Test
    void searchTimeSlot_returnsAvailableSlots() {
        TechnicianDocument tech = new TechnicianDocument();
        tech.setId("tech-1");
        tech.setName("Alex");
        tech.setSkills(List.of("fiber"));
        when(technicianRepository.findActiveBySkills(any())).thenReturn(List.of(tech));
        when(technicianRepository.calendarFor("tech-1")).thenReturn(List.of());

        Instant start = Instant.now().plus(2, ChronoUnit.DAYS).truncatedTo(ChronoUnit.DAYS).plus(14, ChronoUnit.HOURS);
        Instant end = start.plus(2, ChronoUnit.DAYS);

        SearchTimeSlot result =
                service.searchTimeSlot(
                        new SearchTimeSlot(
                                null,
                                null,
                                null,
                                null,
                                null,
                                null,
                                null,
                                new RelatedPlace(
                                        null,
                                        null,
                                        "Chicago",
                                        "AppointmentPlace",
                                        Map.of("latitude", 41.87, "longitude", -87.63),
                                        "Place"),
                                List.of(new TimeSlot(null, null, null, new TimePeriod(start.toString(), end.toString()))),
                                null));

        assertThat(result.id()).isNotBlank();
        assertThat(result.status()).isEqualTo("done");
        assertThat(result.availableTimeSlot()).isNotEmpty();
    }

    @Test
    void createAppointment_requiresValidFor() {
        assertThatThrownBy(() -> service.createAppointment(null, true, "default", "c1"))
                .isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void createAppointment_autoAssignCreatesWorkOrderAndLink() {
        Instant start = Instant.parse("2030-07-15T14:00:00Z");
        Instant end = Instant.parse("2030-07-15T15:00:00Z");

        TechnicianDocument tech = new TechnicianDocument();
        tech.setId("tech-1");
        tech.setSkills(List.of("fiber"));
        when(technicianRepository.findActiveBySkills(any())).thenReturn(List.of(tech));
        when(technicianRepository.calendarFor("tech-1")).thenReturn(List.of());
        when(linkRepository.findByExternalId("CRM-APPT-1")).thenReturn(Optional.empty());
        when(schedulingService.createAppointment(any(), eq("tmf646"), eq(5)))
                .thenReturn(
                        Map.of(
                                "appointmentId",
                                "appt-1",
                                "status",
                                "CREATED",
                                "suggestions",
                                List.of(Map.of("technicianId", "tech-1", "score", 90.0))));
        when(schedulingService.assign(eq("appt-1"), eq("tech-1"), anyString(), eq(false)))
                .thenReturn(new AppointmentDocument());
        when(crmTranslator.translate(any()))
                .thenReturn(new WorkOrder(null, null, "d", "CRM-APPT-1", "2", null, null, List.of(), List.of()));
        when(workOrderService.createFromCrm(anyString(), any(), anyString(), anyBoolean(), any()))
                .thenReturn(
                        new WorkOrder(
                                "wo-1",
                                "/tmf-api/workOrderManagement/v4/workOrder/wo-1",
                                "d",
                                "CRM-APPT-1",
                                "2",
                                "acknowledged",
                                null,
                                List.of(),
                                List.of()));
        when(linkRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        AppointmentDocument saved = new AppointmentDocument();
        saved.setId("appt-1");
        saved.setState("SCHEDULED");
        saved.setAssignedTechnicianId("tech-1");
        saved.setWindow(Map.of("start", start.toString(), "end", end.toString()));
        saved.setServiceLocation(Map.of("lat", 41.87, "lon", -87.63, "address", "Chicago"));
        saved.setCreatedAt(Instant.now());
        when(appointmentRepository.findById("appt-1")).thenReturn(Optional.of(saved));

        Appointment request =
                new Appointment(
                        null,
                        null,
                        "orderDeliveryIntervention",
                        null,
                        "Install",
                        "CRM-APPT-1",
                        null,
                        null,
                        null,
                        null,
                        new RelatedPlace(
                                null,
                                null,
                                "Chicago",
                                "AppointmentPlace",
                                Map.of("latitude", 41.87, "longitude", -87.63),
                                "Place"),
                        null,
                        new TimePeriod(start.toString(), end.toString()));

        Appointment created = service.createAppointment(request, true, "default", "corr-1");

        assertThat(created.id()).isEqualTo("appt-1");
        assertThat(created.status()).isEqualTo("confirmed");
        assertThat(created.relatedEntity()).isNotEmpty();
        verify(schedulingService).assign(eq("appt-1"), eq("tech-1"), anyString(), eq(false));
        verify(workOrderService).createFromCrm(eq("CRM-APPT-1"), any(), eq("default"), eq(true), eq("corr-1"));
        verify(appointmentStatusSyncService).onAppointmentCreated(any(), eq("corr-1"));

        ArgumentCaptor<CrmAppointmentLinkDocument> linkCaptor =
                ArgumentCaptor.forClass(CrmAppointmentLinkDocument.class);
        verify(linkRepository).save(linkCaptor.capture());
        assertThat(linkCaptor.getValue().getWorkOrderId()).isEqualTo("wo-1");
    }

    @Test
    void createAppointment_withoutAutoAssign_skipsAssign() {
        Instant start = Instant.parse("2030-07-16T10:00:00Z");
        Instant end = Instant.parse("2030-07-16T11:00:00Z");

        TechnicianDocument tech = new TechnicianDocument();
        tech.setId("tech-1");
        tech.setSkills(List.of("fiber"));
        when(technicianRepository.findActiveBySkills(any())).thenReturn(List.of(tech));
        when(technicianRepository.calendarFor("tech-1")).thenReturn(List.of());
        when(linkRepository.findByExternalId(any())).thenReturn(Optional.empty());
        when(schedulingService.createAppointment(any(), eq("tmf646"), eq(5)))
                .thenReturn(Map.of("appointmentId", "appt-2", "status", "CREATED", "suggestions", List.of()));
        when(crmTranslator.translate(any()))
                .thenReturn(new WorkOrder(null, null, "d", "CRM-APPT-2", "2", null, null, List.of(), List.of()));
        when(workOrderService.createFromCrm(anyString(), any(), anyString(), eq(false), any()))
                .thenReturn(
                        new WorkOrder(
                                "wo-2",
                                "/tmf-api/workOrderManagement/v4/workOrder/wo-2",
                                "d",
                                "CRM-APPT-2",
                                "2",
                                "acknowledged",
                                null,
                                List.of(),
                                List.of()));
        when(linkRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        AppointmentDocument saved = new AppointmentDocument();
        saved.setId("appt-2");
        saved.setState("PENDING");
        saved.setWindow(Map.of("start", start.toString(), "end", end.toString()));
        saved.setServiceLocation(Map.of("lat", 41.87, "lon", -87.63));
        when(appointmentRepository.findById("appt-2")).thenReturn(Optional.of(saved));

        Appointment request =
                new Appointment(
                        null,
                        null,
                        null,
                        null,
                        null,
                        "CRM-APPT-2",
                        null,
                        null,
                        null,
                        null,
                        new RelatedPlace(null, null, "Chicago", null, Map.of("latitude", 41.87, "longitude", -87.63), null),
                        null,
                        new TimePeriod(start.toString(), end.toString()));

        Appointment created = service.createAppointment(request, false, "default", null);

        assertThat(created.status()).isEqualTo("initialized");
        verify(schedulingService, never()).assign(anyString(), anyString(), anyString(), anyBoolean());
    }

    @Test
    void createAppointment_overlapThrowsConflict() {
        Instant start = Instant.parse("2030-07-17T10:00:00Z");
        Instant end = Instant.parse("2030-07-17T11:00:00Z");

        TechnicianDocument tech = new TechnicianDocument();
        tech.setId("tech-1");
        tech.setSkills(List.of("fiber"));
        when(technicianRepository.findActiveBySkills(any())).thenReturn(List.of(tech));
        when(technicianRepository.calendarFor("tech-1"))
                .thenReturn(List.of(Map.of("start", start.toString(), "end", end.toString())));
        when(linkRepository.findByExternalId(any())).thenReturn(Optional.empty());

        Appointment request =
                new Appointment(
                        null,
                        null,
                        null,
                        null,
                        null,
                        "CRM-APPT-3",
                        null,
                        null,
                        null,
                        null,
                        new RelatedPlace(null, null, "Chicago", null, Map.of("latitude", 41.87, "longitude", -87.63), null),
                        null,
                        new TimePeriod(start.toString(), end.toString()));

        assertThatThrownBy(() -> service.createAppointment(request, true, "default", null))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("no longer available");
    }
}
