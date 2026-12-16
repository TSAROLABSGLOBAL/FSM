package com.wfm.integrated.integration.tmf646.web;

import com.wfm.integrated.integration.tmf646.Tmf646AppointmentService;
import com.wfm.integrated.integration.tmf646.dto.Tmf646Dtos.Appointment;
import com.wfm.integrated.integration.tmf646.dto.Tmf646Dtos.SearchTimeSlot;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/tmf-api/appointment/v4")
public class Tmf646AppointmentController {

    private final Tmf646AppointmentService service;

    public Tmf646AppointmentController(Tmf646AppointmentService service) {
        this.service = service;
    }

    @PostMapping("/searchTimeSlot")
    public ResponseEntity<SearchTimeSlot> createSearchTimeSlot(@RequestBody SearchTimeSlot request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.searchTimeSlot(request));
    }

    @GetMapping("/searchTimeSlot")
    public List<SearchTimeSlot> listSearchTimeSlots(@RequestParam(defaultValue = "50") int limit) {
        return service.listSearchTimeSlots(limit);
    }

    @GetMapping("/searchTimeSlot/{id}")
    public SearchTimeSlot getSearchTimeSlot(@PathVariable String id) {
        return service.getSearchTimeSlot(id);
    }

    @PatchMapping("/searchTimeSlot/{id}")
    public SearchTimeSlot patchSearchTimeSlot(
            @PathVariable String id, @RequestBody Map<String, Object> patch) {
        return service.patchSearchTimeSlot(id, patch);
    }

    @DeleteMapping("/searchTimeSlot/{id}")
    public ResponseEntity<Void> deleteSearchTimeSlot(@PathVariable String id) {
        service.deleteSearchTimeSlot(id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/appointment")
    public ResponseEntity<Appointment> createAppointment(
            @RequestBody Appointment request,
            @RequestParam(defaultValue = "default") String tenant_id,
            @RequestParam(defaultValue = "true") boolean auto_assign,
            @RequestHeader(value = "X-Correlation-Id", required = false) String correlationId) {
        Appointment created = service.createAppointment(request, auto_assign, tenant_id, correlationId);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @GetMapping("/appointment")
    public List<Appointment> listAppointments(@RequestParam(defaultValue = "50") int limit) {
        return service.listAppointments(limit);
    }

    @GetMapping("/appointment/{id}")
    public Appointment getAppointment(@PathVariable String id) {
        return service.getAppointment(id);
    }

    @PatchMapping("/appointment/{id}")
    public Appointment patchAppointment(
            @PathVariable String id,
            @RequestBody Map<String, Object> patch,
            @RequestHeader(value = "X-Correlation-Id", required = false) String correlationId) {
        return service.patchAppointment(id, patch, correlationId);
    }

    @DeleteMapping("/appointment/{id}")
    public ResponseEntity<Void> deleteAppointment(
            @PathVariable String id,
            @RequestHeader(value = "X-Correlation-Id", required = false) String correlationId) {
        service.deleteAppointment(id, correlationId);
        return ResponseEntity.noContent().build();
    }
}
