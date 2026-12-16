package com.wfm.integrated.integration.tmf646.web;

import com.wfm.integrated.common.util.IdGenerator;
import com.wfm.integrated.integration.tmf646.dto.Tmf646Dtos.EventSubscription;
import com.wfm.integrated.integration.tmf646.dto.Tmf646Dtos.Hub;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/tmf-api/appointment/v4")
public class Tmf646EventHubController {

    private final Map<String, Hub> hubs = new ConcurrentHashMap<>();
    private final List<Map<String, Object>> eventLog = new CopyOnWriteArrayList<>();

    @PostMapping("/hub")
    public ResponseEntity<EventSubscription> registerHub(@RequestBody Hub request) {
        String id = IdGenerator.newId();
        Hub hub = new Hub(id, request.callback(), request.query());
        hubs.put(id, hub);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new EventSubscription(id, hub.callback(), hub.query()));
    }

    @GetMapping("/hub")
    public List<Hub> listHubs() {
        return List.copyOf(hubs.values());
    }

    @DeleteMapping("/hub/{id}")
    public ResponseEntity<Void> deleteHub(@PathVariable String id) {
        hubs.remove(id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/listener/appointmentCreateEvent")
    public ResponseEntity<Void> appointmentCreate(@RequestBody Map<String, Object> event) {
        eventLog.add(event);
        return ResponseEntity.accepted().build();
    }

    @PostMapping("/listener/appointmentStateChangeEvent")
    public ResponseEntity<Void> appointmentStateChange(@RequestBody Map<String, Object> event) {
        eventLog.add(event);
        return ResponseEntity.accepted().build();
    }

    @PostMapping("/listener/appointmentAttributeValueChangeEvent")
    public ResponseEntity<Void> appointmentAttributeChange(@RequestBody Map<String, Object> event) {
        eventLog.add(event);
        return ResponseEntity.accepted().build();
    }

    @PostMapping("/listener/appointmentDeleteEvent")
    public ResponseEntity<Void> appointmentDelete(@RequestBody Map<String, Object> event) {
        eventLog.add(event);
        return ResponseEntity.accepted().build();
    }

    @PostMapping("/listener/searchTimeSlotCreateEvent")
    public ResponseEntity<Void> searchCreate(@RequestBody Map<String, Object> event) {
        eventLog.add(event);
        return ResponseEntity.accepted().build();
    }

    @PostMapping("/listener/searchTimeSlotStateChangeEvent")
    public ResponseEntity<Void> searchStateChange(@RequestBody Map<String, Object> event) {
        eventLog.add(event);
        return ResponseEntity.accepted().build();
    }

    @PostMapping("/listener/searchTimeSlotAttributeValueChangeEvent")
    public ResponseEntity<Void> searchAttributeChange(@RequestBody Map<String, Object> event) {
        eventLog.add(event);
        return ResponseEntity.accepted().build();
    }

    @PostMapping("/listener/searchTimeSlotDeleteEvent")
    public ResponseEntity<Void> searchDelete(@RequestBody Map<String, Object> event) {
        eventLog.add(event);
        return ResponseEntity.accepted().build();
    }

    @GetMapping("/listener/events")
    public List<Map<String, Object>> listEvents() {
        return List.copyOf(eventLog);
    }
}
