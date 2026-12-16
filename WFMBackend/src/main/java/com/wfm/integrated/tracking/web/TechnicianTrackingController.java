package com.wfm.integrated.tracking.web;

import com.wfm.integrated.tracking.service.TechnicianTrackingService;
import com.wfm.integrated.tracking.web.dto.TechnicianLocationRequest;
import com.wfm.integrated.tracking.web.dto.TechnicianLocationResponse;
import com.wfm.integrated.tracking.web.dto.TechnicianTravelHistoryResponse;
import jakarta.validation.Valid;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class TechnicianTrackingController {

    private final TechnicianTrackingService trackingService;

    public TechnicianTrackingController(TechnicianTrackingService trackingService) {
        this.trackingService = trackingService;
    }

    @PostMapping("/technicians/{technicianId}/locations")
    @ResponseStatus(HttpStatus.CREATED)
    public TechnicianLocationResponse captureLocation(
            @PathVariable String technicianId,
            @Valid @RequestBody TechnicianLocationRequest request) {
        return trackingService.captureLocation(technicianId, request);
    }

    @GetMapping("/technicians/{technicianId}/locations/latest")
    public TechnicianLocationResponse getLatestLocation(@PathVariable String technicianId) {
        return trackingService.getLatestLocation(technicianId);
    }

    @GetMapping("/technicians/{technicianId}/locations")
    public List<TechnicianLocationResponse> listLocationHistory(
            @PathVariable String technicianId,
            @RequestParam(defaultValue = "100") int limit) {
        return trackingService.listLocationHistory(technicianId, limit);
    }

    @GetMapping({
        "/api/technicians/{technicianId}/travel-history",
        "/technicians/{technicianId}/travel-history"
    })
    public List<TechnicianTravelHistoryResponse> getTravelHistory(
            @PathVariable String technicianId,
            @RequestParam(required = false) Instant startTime,
            @RequestParam(required = false) Instant endTime,
            @RequestParam(defaultValue = "1000") int limit) {
        return trackingService.getTravelHistory(technicianId, startTime, endTime, limit);
    }

    @GetMapping("/technicians/{technicianId}/locations/stream-info")
    public Map<String, String> getStreamInfo(@PathVariable String technicianId) {
        return trackingService.websocketTopics(technicianId);
    }
}
