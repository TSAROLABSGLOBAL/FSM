package com.wfm.integrated.integration.tmf621.web;

import com.wfm.integrated.integration.tmf621.Tmf621TroubleTicketService;
import com.wfm.integrated.integration.tmf621.dto.Tmf621Dtos.TroubleTicket;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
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
@RequestMapping("/tmf-api/troubleTicket/v4")
public class Tmf621TroubleTicketController {

    private final Tmf621TroubleTicketService service;

    public Tmf621TroubleTicketController(Tmf621TroubleTicketService service) {
        this.service = service;
    }

    @PostMapping("/troubleTicket")
    public ResponseEntity<TroubleTicket> createTroubleTicket(
            @RequestBody TroubleTicket request,
            @RequestParam(defaultValue = "default") String tenant_id,
            @RequestParam(defaultValue = "true") boolean auto_assign,
            @RequestHeader(value = "X-Correlation-Id", required = false) String correlationId) {
        TroubleTicket created = service.create(request, tenant_id, auto_assign, correlationId);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @GetMapping("/troubleTicket")
    public List<TroubleTicket> listTroubleTickets() {
        return service.list();
    }

    @GetMapping("/troubleTicket/{id}")
    public TroubleTicket getTroubleTicket(@PathVariable String id) {
        return service.get(id);
    }

    @PatchMapping("/troubleTicket/{id}")
    public TroubleTicket patchTroubleTicket(
            @PathVariable String id, @RequestBody Map<String, Object> patch) {
        return service.patch(id, patch);
    }
}
