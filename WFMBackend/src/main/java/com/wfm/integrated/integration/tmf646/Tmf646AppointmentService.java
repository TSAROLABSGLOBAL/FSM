package com.wfm.integrated.integration.tmf646;

import com.wfm.integrated.common.exception.BusinessRuleViolationException;
import com.wfm.integrated.common.exception.ResourceNotFoundException;
import com.wfm.integrated.common.util.IdGenerator;
import com.wfm.integrated.integration.crm.CrmAppointmentStatusSyncService;
import com.wfm.integrated.integration.crm.CrmToTmf697Translator;
import com.wfm.integrated.integration.crm.domain.CrmAppointmentLinkDocument;
import com.wfm.integrated.integration.crm.repository.CrmAppointmentLinkRepository;
import com.wfm.integrated.integration.tmf646.dto.Tmf646Dtos.Appointment;
import com.wfm.integrated.integration.tmf646.dto.Tmf646Dtos.RelatedParty;
import com.wfm.integrated.integration.tmf646.dto.Tmf646Dtos.RelatedPlace;
import com.wfm.integrated.integration.tmf646.dto.Tmf646Dtos.SearchTimeSlot;
import com.wfm.integrated.integration.tmf646.dto.Tmf646Dtos.TimePeriod;
import com.wfm.integrated.integration.tmf646.dto.Tmf646Dtos.TimeSlot;
import com.wfm.integrated.integration.tmf697.Tmf697WorkOrderService;
import com.wfm.integrated.integration.tmf697.dto.Tmf697Dtos.WorkOrder;
import com.wfm.integrated.scheduling.domain.AppointmentDocument;
import com.wfm.integrated.scheduling.repository.AppointmentRepository;
import com.wfm.integrated.scheduling.service.SchedulingScoring;
import com.wfm.integrated.scheduling.service.SchedulingService;
import com.wfm.integrated.vendor.domain.TechnicianDocument;
import com.wfm.integrated.vendor.repository.TechnicianRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class Tmf646AppointmentService {

    private static final int DEFAULT_DURATION_MINUTES = 60;
    private static final int TRAVEL_BUFFER_MINUTES = 15;
    private static final int MAX_SEARCH_DAYS = 7;
    private static final LocalTime BUSINESS_START = LocalTime.of(8, 0);
    private static final LocalTime BUSINESS_END = LocalTime.of(17, 0);
    private static final List<String> DEFAULT_SKILLS = List.of("fiber");

    private final SchedulingService schedulingService;
    private final AppointmentRepository appointmentRepository;
    private final TechnicianRepository technicianRepository;
    private final CrmAppointmentLinkRepository linkRepository;
    private final Tmf697WorkOrderService workOrderService;
    private final CrmToTmf697Translator crmTranslator;
    private final CrmAppointmentStatusSyncService appointmentStatusSyncService;
    private final Map<String, SearchTimeSlot> searchStore = new ConcurrentHashMap<>();

    public Tmf646AppointmentService(
            SchedulingService schedulingService,
            AppointmentRepository appointmentRepository,
            TechnicianRepository technicianRepository,
            CrmAppointmentLinkRepository linkRepository,
            Tmf697WorkOrderService workOrderService,
            CrmToTmf697Translator crmTranslator,
            CrmAppointmentStatusSyncService appointmentStatusSyncService) {
        this.schedulingService = schedulingService;
        this.appointmentRepository = appointmentRepository;
        this.technicianRepository = technicianRepository;
        this.linkRepository = linkRepository;
        this.workOrderService = workOrderService;
        this.crmTranslator = crmTranslator;
        this.appointmentStatusSyncService = appointmentStatusSyncService;
    }

    public SearchTimeSlot searchTimeSlot(SearchTimeSlot request) {
        Instant now = Instant.now();
        TimePeriod range = resolveSearchRange(request);
        int duration = DEFAULT_DURATION_MINUTES;
        List<String> skills = DEFAULT_SKILLS;
        Map<String, Object> location = extractLocation(request.relatedPlace());

        List<TimeSlot> available = new ArrayList<>();
        LocalDate day = Instant.parse(range.startDateTime()).atZone(ZoneOffset.UTC).toLocalDate();
        LocalDate endDay = Instant.parse(range.endDateTime()).atZone(ZoneOffset.UTC).toLocalDate();
        int days = 0;
        while (!day.isAfter(endDay) && days < MAX_SEARCH_DAYS) {
            for (LocalTime slotStart = BUSINESS_START;
                    !slotStart.plusMinutes(duration).isAfter(BUSINESS_END);
                    slotStart = slotStart.plusHours(1)) {
                Instant start = day.atTime(slotStart).toInstant(ZoneOffset.UTC);
                Instant end = start.plus(duration, ChronoUnit.MINUTES);
                if (start.isBefore(now)) {
                    continue;
                }
                if (hasAvailableTechnician(skills, location, start, end, duration)) {
                    String slotId = "slot-" + start.getEpochSecond();
                    available.add(
                            new TimeSlot(
                                    slotId,
                                    Tmf646Mapper.SEARCH_HREF_PREFIX + "slot/" + slotId,
                                    null,
                                    new TimePeriod(start.toString(), end.toString())));
                }
            }
            day = day.plusDays(1);
            days++;
        }

        String id = IdGenerator.newId();
        SearchTimeSlot result =
                new SearchTimeSlot(
                        id,
                        Tmf646Mapper.SEARCH_HREF_PREFIX + id,
                        now.toString(),
                        available.isEmpty() ? "noSlots" : "success",
                        available,
                        request.relatedEntity(),
                        request.relatedParty(),
                        request.relatedPlace(),
                        request.requestedTimeSlot(),
                        "done");
        searchStore.put(id, result);
        return result;
    }

    public List<SearchTimeSlot> listSearchTimeSlots(int limit) {
        return searchStore.values().stream().limit(Math.max(1, limit)).toList();
    }

    public SearchTimeSlot getSearchTimeSlot(String id) {
        SearchTimeSlot found = searchStore.get(id);
        if (found == null) {
            throw new ResourceNotFoundException("SearchTimeSlot not found: " + id);
        }
        return found;
    }

    public SearchTimeSlot patchSearchTimeSlot(String id, Map<String, Object> patch) {
        SearchTimeSlot existing = getSearchTimeSlot(id);
        // POC: re-run search with patched requested window if provided; otherwise return existing
        if (patch.containsKey("requestedTimeSlot") || patch.containsKey("relatedPlace")) {
            SearchTimeSlot refreshed = searchTimeSlot(existing);
            searchStore.put(id, refreshed);
            return new SearchTimeSlot(
                    id,
                    existing.href(),
                    refreshed.searchDate(),
                    refreshed.searchResult(),
                    refreshed.availableTimeSlot(),
                    existing.relatedEntity(),
                    existing.relatedParty(),
                    existing.relatedPlace(),
                    existing.requestedTimeSlot(),
                    refreshed.status());
        }
        return existing;
    }

    public void deleteSearchTimeSlot(String id) {
        if (searchStore.remove(id) == null) {
            throw new ResourceNotFoundException("SearchTimeSlot not found: " + id);
        }
    }

    public Appointment createAppointment(
            Appointment request, boolean autoAssign, String tenantId, String correlationId) {
        if (request == null || request.validFor() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "validFor is required");
        }
        if (request.validFor().startDateTime() == null || request.validFor().startDateTime().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "validFor.startDateTime is required");
        }
        if (request.validFor().endDateTime() == null || request.validFor().endDateTime().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "validFor.endDateTime is required");
        }

        Instant start;
        Instant end;
        try {
            start = Instant.parse(request.validFor().startDateTime());
            end = Instant.parse(request.validFor().endDateTime());
        } catch (Exception ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "validFor timestamps must be ISO-8601");
        }
        if (!end.isAfter(start)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "validFor.endDateTime must be after startDateTime");
        }

        String externalId =
                request.externalId() != null && !request.externalId().isBlank()
                        ? request.externalId()
                        : "APPT-" + IdGenerator.newId();
        Optional<CrmAppointmentLinkDocument> existing = linkRepository.findByExternalId(externalId);
        if (existing.isPresent()) {
            AppointmentDocument doc =
                    appointmentRepository
                            .findById(existing.get().getAppointmentId())
                            .orElseThrow(() -> new ResourceNotFoundException("Appointment not found"));
            return Tmf646Mapper.toAppointment(doc, existing.get());
        }

        int durationMinutes =
                (int) Math.max(15, ChronoUnit.MINUTES.between(start, end));
        Map<String, Object> location = extractLocation(request.relatedPlace());
        List<String> skills = DEFAULT_SKILLS;

        if (!hasAvailableTechnician(skills, location, start, end, durationMinutes)) {
            throw new BusinessRuleViolationException("Requested time slot is no longer available");
        }

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("serviceLocation", location);
        body.put("window", Map.of("start", start.toString(), "end", end.toString()));
        body.put("requiredSkills", skills);
        body.put("durationMinutes", durationMinutes);

        Map<String, Object> created =
                schedulingService.createAppointment(body, "tmf646", 5);
        String appointmentId = String.valueOf(created.get("appointmentId"));

        String assignedTechId = null;
        if (autoAssign) {
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> suggestions =
                    created.get("suggestions") instanceof List<?> list
                            ? (List<Map<String, Object>>) list
                            : List.of();
            if (suggestions.isEmpty()) {
                appointmentRepository
                        .findById(appointmentId)
                        .ifPresent(a -> appointmentRepository.updateFields(appointmentId, ap -> ap.setState("FAILED")));
                throw new BusinessRuleViolationException("No technician available to auto-assign for the selected slot");
            }
            assignedTechId = String.valueOf(suggestions.get(0).get("technicianId"));
            schedulingService.assign(appointmentId, assignedTechId, "tmf646-auto", false);
        }

        String crmOrderId = externalId;
        WorkOrder workOrder =
                createLinkedWorkOrder(request, crmOrderId, start, end, location, autoAssign, correlationId, tenantId);

        CrmAppointmentLinkDocument link = new CrmAppointmentLinkDocument();
        link.setAppointmentId(appointmentId);
        link.setExternalId(externalId);
        link.setCrmOrderId(crmOrderId);
        link.setWorkOrderId(workOrder.id());
        link.setCategory(request.category() != null ? request.category() : "orderDeliveryIntervention");
        link.setDescription(
                request.description() != null
                        ? request.description()
                        : "Customer appointment for broadband installation");
        link.setRelatedPlace(Tmf646Mapper.placeToMap(request.relatedPlace()));
        link.setRelatedParty(Tmf646Mapper.partiesToMaps(request.relatedParty()));
        link.setRelatedEntity(Tmf646Mapper.entitiesToMaps(request.relatedEntity()));
        link.setTmfStatus(autoAssign && assignedTechId != null ? "confirmed" : "initialized");
        link = linkRepository.save(link);

        AppointmentDocument doc =
                appointmentRepository
                        .findById(appointmentId)
                        .orElseThrow(() -> new ResourceNotFoundException("Appointment not found after create"));

        Appointment response = Tmf646Mapper.toAppointment(doc, link);
        appointmentStatusSyncService.onAppointmentCreated(response, correlationId);
        return response;
    }

    public List<Appointment> listAppointments(int limit) {
        List<CrmAppointmentLinkDocument> links = linkRepository.findAll();
        List<Appointment> out = new ArrayList<>();
        for (CrmAppointmentLinkDocument link : links) {
            if (out.size() >= limit) {
                break;
            }
            appointmentRepository
                    .findById(link.getAppointmentId())
                    .ifPresent(doc -> out.add(Tmf646Mapper.toAppointment(doc, link)));
        }
        return out;
    }

    public Appointment getAppointment(String id) {
        AppointmentDocument doc =
                appointmentRepository
                        .findById(id)
                        .orElseThrow(() -> new ResourceNotFoundException("Appointment not found: " + id));
        CrmAppointmentLinkDocument link = linkRepository.findByAppointmentId(id).orElse(null);
        return Tmf646Mapper.toAppointment(doc, link);
    }

    public Appointment patchAppointment(String id, Map<String, Object> patch, String correlationId) {
        AppointmentDocument doc =
                appointmentRepository
                        .findById(id)
                        .orElseThrow(() -> new ResourceNotFoundException("Appointment not found: " + id));
        CrmAppointmentLinkDocument link =
                linkRepository
                        .findByAppointmentId(id)
                        .orElseThrow(() -> new ResourceNotFoundException("Appointment link not found: " + id));

        if (patch.containsKey("status")) {
            String status = String.valueOf(patch.get("status"));
            if ("cancelled".equals(status)) {
                return cancelAppointment(id, "Cancelled via PATCH", correlationId);
            }
            if ("confirmed".equals(status) && !"SCHEDULED".equals(doc.getState())) {
                List<Map<String, Object>> suggestions = schedulingService.getSuggestions(id, 1);
                if (suggestions.isEmpty()) {
                    throw new BusinessRuleViolationException("Cannot confirm appointment; no technician available");
                }
                schedulingService.assign(id, String.valueOf(suggestions.get(0).get("technicianId")), "tmf646-patch", false);
                link.setTmfStatus("confirmed");
                linkRepository.save(link);
            } else {
                link.setTmfStatus(status);
                linkRepository.save(link);
            }
        }

        if (patch.containsKey("validFor") && patch.get("validFor") instanceof Map<?, ?> vf) {
            Map<String, Object> body = new LinkedHashMap<>();
            Object start = vf.get("startDateTime");
            Object end = vf.get("endDateTime");
            if (start == null || end == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "validFor.startDateTime and endDateTime required");
            }
            body.put("window", Map.of("start", String.valueOf(start), "end", String.valueOf(end)));
            try {
                schedulingService.patchAppointment(id, body, "tmf646");
            } catch (BusinessRuleViolationException ex) {
                throw ex;
            }
        }

        if (patch.containsKey("description")) {
            link.setDescription(String.valueOf(patch.get("description")));
            linkRepository.save(link);
        }
        if (patch.containsKey("category")) {
            link.setCategory(String.valueOf(patch.get("category")));
            linkRepository.save(link);
        }

        AppointmentDocument updated =
                appointmentRepository
                        .findById(id)
                        .orElseThrow(() -> new ResourceNotFoundException("Appointment not found: " + id));
        CrmAppointmentLinkDocument updatedLink =
                linkRepository.findByAppointmentId(id).orElse(link);
        Appointment response = Tmf646Mapper.toAppointment(updated, updatedLink);
        appointmentStatusSyncService.onAppointmentStateChanged(response, correlationId);
        return response;
    }

    public void deleteAppointment(String id, String correlationId) {
        cancelAppointment(id, "Deleted via TMF646 DELETE", correlationId);
    }

    public Appointment cancelAppointment(String id, String reason, String correlationId) {
        AppointmentDocument doc =
                appointmentRepository
                        .findById(id)
                        .orElseThrow(() -> new ResourceNotFoundException("Appointment not found: " + id));
        if ("CANCELLED".equals(doc.getState())) {
            throw new BusinessRuleViolationException("Appointment already cancelled");
        }

        if ("SCHEDULED".equals(doc.getState()) || "PENDING".equals(doc.getState())) {
            try {
                schedulingService.cancel(id, reason != null ? reason : "Cancelled", "tmf646");
            } catch (BusinessRuleViolationException ex) {
                // PENDING may not be cancellable in all paths; force state
                appointmentRepository.updateFields(
                        id,
                        ap -> {
                            ap.setState("CANCELLED");
                            ap.setCancellationReason(reason);
                            ap.setCancelledAt(Instant.now().toString());
                            ap.setCancelledBy("tmf646");
                        });
            }
        }

        CrmAppointmentLinkDocument link =
                linkRepository
                        .findByAppointmentId(id)
                        .orElse(null);
        if (link != null) {
            link.setTmfStatus("cancelled");
            linkRepository.save(link);
            if (link.getWorkOrderId() != null) {
                try {
                    workOrderService.delete(link.getWorkOrderId());
                } catch (Exception ignored) {
                    // work order may already be cancelled
                }
            }
        }

        AppointmentDocument updated =
                appointmentRepository
                        .findById(id)
                        .orElseThrow(() -> new ResourceNotFoundException("Appointment not found: " + id));
        Appointment response = Tmf646Mapper.toAppointment(updated, link);
        appointmentStatusSyncService.onAppointmentStateChanged(response, correlationId);
        return response;
    }

    private WorkOrder createLinkedWorkOrder(
            Appointment request,
            String crmOrderId,
            Instant start,
            Instant end,
            Map<String, Object> location,
            boolean autoAssign,
            String correlationId,
            String tenantId) {
        Map<String, Object> crmPayload = new LinkedHashMap<>();
        crmPayload.put("crmOrderId", crmOrderId);
        crmPayload.put("product", "BroadbandInstallation");
        crmPayload.put("priority", "2");
        crmPayload.put("requestedCompletionDate", end.toString());
        crmPayload.put("correlationId", correlationId);
        crmPayload.put("address", location.get("address"));
        crmPayload.put("latitude", location.get("lat"));
        crmPayload.put("longitude", location.get("lon"));

        if (request.relatedParty() != null && !request.relatedParty().isEmpty()) {
            RelatedParty customer = request.relatedParty().get(0);
            crmPayload.put("customerId", customer.id());
            crmPayload.put("customerName", customer.name());
        } else {
            crmPayload.put("customerId", "CUST-APPT");
            crmPayload.put("customerName", "Appointment Customer");
        }

        WorkOrder tmfRequest = crmTranslator.translate(crmPayload);
        return workOrderService.createFromCrm(crmOrderId, tmfRequest, tenantId, autoAssign, correlationId);
    }

    private boolean hasAvailableTechnician(
            List<String> skills,
            Map<String, Object> location,
            Instant start,
            Instant end,
            int durationMinutes) {
        List<TechnicianDocument> techs =
                skills == null || skills.isEmpty()
                        ? technicianRepository.findActive()
                        : technicianRepository.findActiveBySkills(skills);
        if (techs.isEmpty()) {
            techs = technicianRepository.findActive();
        }
        String wStart = start.toString();
        String wEnd = end.toString();
        for (TechnicianDocument tech : techs) {
            List<Map<String, Object>> calendar = technicianRepository.calendarFor(tech.getId());
            if (SchedulingScoring.isAvailableInWindow(
                    calendar, wStart, wEnd, durationMinutes, TRAVEL_BUFFER_MINUTES)) {
                return true;
            }
        }
        return false;
    }

    private TimePeriod resolveSearchRange(SearchTimeSlot request) {
        if (request != null
                && request.requestedTimeSlot() != null
                && !request.requestedTimeSlot().isEmpty()
                && request.requestedTimeSlot().get(0).validFor() != null) {
            TimePeriod vf = request.requestedTimeSlot().get(0).validFor();
            if (vf.startDateTime() != null && vf.endDateTime() != null) {
                return vf;
            }
        }
        Instant start = Instant.now().truncatedTo(ChronoUnit.HOURS).plus(1, ChronoUnit.HOURS);
        Instant end = start.plus(3, ChronoUnit.DAYS);
        return new TimePeriod(start.toString(), end.toString());
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> extractLocation(RelatedPlace place) {
        Map<String, Object> location = new HashMap<>();
        location.put("address", "233 S Wacker Dr, Chicago");
        location.put("lat", 41.878876);
        location.put("lon", -87.635915);
        if (place == null) {
            return location;
        }
        if (place.name() != null && !place.name().isBlank()) {
            location.put("address", place.name());
        }
        Map<String, Object> geo = place.geographicLocation();
        if (geo != null) {
            Object lat = geo.getOrDefault("latitude", geo.get("lat"));
            Object lon = geo.getOrDefault("longitude", geo.getOrDefault("lon", geo.get("lng")));
            if (lat != null) {
                location.put("lat", toDouble(lat));
            }
            if (lon != null) {
                location.put("lon", toDouble(lon));
            }
        }
        return location;
    }

    private static double toDouble(Object value) {
        if (value instanceof Number n) {
            return n.doubleValue();
        }
        try {
            return Double.parseDouble(String.valueOf(value));
        } catch (NumberFormatException ex) {
            return 0;
        }
    }
}
