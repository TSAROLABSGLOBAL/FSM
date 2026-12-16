package com.wfm.integrated.scheduling.web;

import com.wfm.integrated.scheduling.domain.AppointmentDocument;
import com.wfm.integrated.scheduling.service.SchedulingAnalyticsService;
import com.wfm.integrated.scheduling.service.SchedulingAnalyticsService.SchedulingKpiResult;
import com.wfm.integrated.scheduling.service.SchedulingService;
import com.wfm.integrated.security.SecuritySupport;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public class SchedulingController {

    private final SchedulingService schedulingService;
    private final SchedulingAnalyticsService analyticsService;

    public SchedulingController(
            SchedulingService schedulingService,
            SchedulingAnalyticsService analyticsService) {
        this.schedulingService = schedulingService;
        this.analyticsService = analyticsService;
    }

    @GetMapping("/scheduling/health")
    public Map<String, String> health() {
        return Map.of("status", "healthy", "service", "scheduling-service");
    }

    @GetMapping("/appointments")
    public List<AppointmentDocument> listAppointments(
            @RequestParam(required = false) String state,
            @RequestParam(required = false) String states,
            @RequestParam(defaultValue = "500") int limit) {
        List<String> stateList =
                states != null && !states.isBlank()
                        ? Arrays.stream(states.split(",")).map(String::trim).map(String::toUpperCase).toList()
                        : null;
        return schedulingService.listAppointments(state, stateList, limit);
    }

    @PostMapping("/appointments")
    public Map<String, Object> createAppointment(
            @RequestBody Map<String, Object> body, @RequestParam(defaultValue = "5") int top_n) {
        return schedulingService.createAppointment(body, SecuritySupport.userId(), top_n);
    }

    @GetMapping("/appointments/{appointmentId}/suggestions")
    public List<Map<String, Object>> suggestions(
            @PathVariable String appointmentId, @RequestParam(defaultValue = "5") int top_n) {
        return schedulingService.getSuggestions(appointmentId, top_n);
    }

    @PostMapping("/appointments/{appointmentId}/assign")
    public AppointmentDocument assign(
            @PathVariable String appointmentId, @RequestBody Map<String, Object> body) {
        return schedulingService.assign(
                appointmentId,
                String.valueOf(body.get("technicianId")),
                body.get("assignedBy") != null ? String.valueOf(body.get("assignedBy")) : SecuritySupport.userId(),
                Boolean.TRUE.equals(body.get("manual")));
    }

    @PostMapping("/appointments/{appointmentId}/unassign")
    public AppointmentDocument unassign(
            @PathVariable String appointmentId, @RequestBody(required = false) Map<String, Object> body) {
        String by =
                body != null && body.get("unassignedBy") != null
                        ? String.valueOf(body.get("unassignedBy"))
                        : SecuritySupport.userId();
        return schedulingService.unassign(appointmentId, by);
    }

    @PostMapping("/appointments/{appointmentId}/cancel")
    public AppointmentDocument cancel(
            @PathVariable String appointmentId, @RequestBody Map<String, Object> body) {
        return schedulingService.cancel(
                appointmentId,
                String.valueOf(body.get("cancellationReason")),
                body.get("cancelledBy") != null ? String.valueOf(body.get("cancelledBy")) : SecuritySupport.userId());
    }

    @PatchMapping("/appointments/{appointmentId}")
    public AppointmentDocument patchAppointment(
            @PathVariable String appointmentId, @RequestBody Map<String, Object> body) {
        return schedulingService.patchAppointment(appointmentId, body, SecuritySupport.userId());
    }

    @GetMapping("/technicians")
    public List<Map<String, Object>> listTechnicians(@RequestParam(required = false) String skills) {
        List<String> skillList =
                skills != null && !skills.isBlank()
                        ? Arrays.stream(skills.split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList()
                        : null;
        return schedulingService.listTechnicians(skillList);
    }

    @GetMapping("/config/scheduling")
    public Map<String, Object> getConfig() {
        return schedulingService.getSchedulingConfig();
    }

    @PutMapping("/config/scheduling")
    public Map<String, Object> putConfig(@RequestBody Map<String, Object> body) {
        return schedulingService.updateSchedulingConfig(body);
    }

    @GetMapping("/analytics/scheduling")
    public SchedulingKpiResult schedulingAnalytics(
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to) {
        Instant toInstant = to != null ? Instant.parse(to) : Instant.now();
        Instant fromInstant = from != null ? Instant.parse(from) : toInstant.minus(30, ChronoUnit.DAYS);
        return analyticsService.computeKpis(fromInstant, toInstant, SecuritySupport.tenantId());
    }
}
