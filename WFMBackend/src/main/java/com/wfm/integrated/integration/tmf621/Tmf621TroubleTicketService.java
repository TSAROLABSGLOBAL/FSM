package com.wfm.integrated.integration.tmf621;

import com.wfm.integrated.common.exception.BusinessRuleViolationException;
import com.wfm.integrated.common.exception.ResourceNotFoundException;
import com.wfm.integrated.common.util.IdGenerator;
import com.wfm.integrated.integration.crm.CrmTroubleTicketCallbackClient;
import com.wfm.integrated.integration.crm.domain.CrmTroubleTicketLinkDocument;
import com.wfm.integrated.integration.crm.repository.CrmTroubleTicketLinkRepository;
import com.wfm.integrated.integration.tmf621.dto.Tmf621Dtos.TroubleTicket;
import com.wfm.integrated.integration.tmf697.Tmf697WorkOrderService;
import com.wfm.integrated.integration.tmf697.dto.Tmf697Dtos.WorkOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Service;

@Service
public class Tmf621TroubleTicketService {

    private final TicketToTmf697Translator ticketToTmf697Translator;
    private final Tmf697WorkOrderService workOrderService;
    private final CrmTroubleTicketLinkRepository linkRepository;
    private final Tmf621TroubleTicketMapper mapper;
    private final CrmTroubleTicketCallbackClient callbackClient;

    public Tmf621TroubleTicketService(
            TicketToTmf697Translator ticketToTmf697Translator,
            Tmf697WorkOrderService workOrderService,
            CrmTroubleTicketLinkRepository linkRepository,
            Tmf621TroubleTicketMapper mapper,
            CrmTroubleTicketCallbackClient callbackClient) {
        this.ticketToTmf697Translator = ticketToTmf697Translator;
        this.workOrderService = workOrderService;
        this.linkRepository = linkRepository;
        this.mapper = mapper;
        this.callbackClient = callbackClient;
    }

    public TroubleTicket create(
            TroubleTicket request, String tenantId, boolean autoAssign, String correlationId) {
        validateCreate(request);
        String externalId = request.externalId();

        Optional<CrmTroubleTicketLinkDocument> existing = linkRepository.findByExternalId(externalId);
        if (existing.isPresent()) {
            return mapper.toTroubleTicket(existing.get());
        }

        return createInternal(null, request, tenantId, autoAssign, correlationId);
    }

    public TroubleTicket createFromCrm(
            String crmTicketId,
            TroubleTicket request,
            String tenantId,
            boolean autoAssign,
            String correlationId) {
        validateCreate(request);
        Optional<CrmTroubleTicketLinkDocument> existing = linkRepository.findByCrmTicketId(crmTicketId);
        if (existing.isPresent()) {
            return mapper.toTroubleTicket(existing.get());
        }
        Optional<CrmTroubleTicketLinkDocument> byExternal =
                linkRepository.findByExternalId(
                        request.externalId() != null ? request.externalId() : crmTicketId);
        if (byExternal.isPresent()) {
            return mapper.toTroubleTicket(byExternal.get());
        }

        TroubleTicket normalized =
                new TroubleTicket(
                        request.id(),
                        request.href(),
                        request.externalId() != null ? request.externalId() : crmTicketId,
                        request.name(),
                        request.description(),
                        request.ticketType(),
                        request.severity(),
                        request.priority(),
                        request.status(),
                        request.creationDate(),
                        request.lastUpdate(),
                        request.expectedResolutionDate(),
                        request.relatedParty(),
                        request.relatedEntity(),
                        request.relatedPlace(),
                        request.note());

        return createInternal(crmTicketId, normalized, tenantId, autoAssign, correlationId);
    }

    public List<TroubleTicket> list() {
        List<TroubleTicket> tickets = new ArrayList<>();
        for (CrmTroubleTicketLinkDocument link : linkRepository.findAll()) {
            tickets.add(mapper.toTroubleTicket(link));
        }
        return tickets;
    }

    public TroubleTicket get(String id) {
        CrmTroubleTicketLinkDocument link =
                linkRepository
                        .findByTicketId(id)
                        .orElseThrow(() -> new ResourceNotFoundException("Trouble ticket not found: " + id));
        return mapper.toTroubleTicket(link);
    }

    public TroubleTicket patch(String id, Map<String, Object> patch) {
        CrmTroubleTicketLinkDocument link =
                linkRepository
                        .findByTicketId(id)
                        .orElseThrow(() -> new ResourceNotFoundException("Trouble ticket not found: " + id));

        boolean statusChanged = false;
        if (patch.containsKey("status")) {
            String status = String.valueOf(patch.get("status"));
            if (!status.equals(link.getTmfStatus())) {
                link.setTmfStatus(status);
                statusChanged = true;
            }
        }
        if (patch.containsKey("description")) {
            link.setDescription(String.valueOf(patch.get("description")));
        }
        if (patch.containsKey("severity")) {
            link.setSeverity(String.valueOf(patch.get("severity")));
        }
        if (patch.containsKey("priority")) {
            link.setPriority(String.valueOf(patch.get("priority")));
        }
        if (patch.containsKey("name")) {
            link.setName(String.valueOf(patch.get("name")));
        }
        linkRepository.save(link);
        TroubleTicket ticket = mapper.toTroubleTicket(link);
        if (statusChanged) {
            callbackClient.notifyTroubleTicketStateChange(ticket, null);
        }
        return ticket;
    }

    private TroubleTicket createInternal(
            String crmTicketId,
            TroubleTicket request,
            String tenantId,
            boolean autoAssign,
            String correlationId) {
        WorkOrder tmf697Request = ticketToTmf697Translator.translate(request);
        String crmKey = crmTicketId != null ? crmTicketId : request.externalId();

        WorkOrder createdWo =
                workOrderService.createFromCrm(crmKey, tmf697Request, tenantId, autoAssign, correlationId);

        String ticketId = IdGenerator.newId();
        CrmTroubleTicketLinkDocument link = new CrmTroubleTicketLinkDocument();
        link.setTicketId(ticketId);
        link.setCrmTicketId(crmKey);
        link.setExternalId(request.externalId() != null ? request.externalId() : crmKey);
        link.setWorkOrderId(createdWo.id());
        link.setTmfStatus("acknowledged");
        mapper.applyTicketFields(link, request);

        List<Map<String, Object>> entities = new ArrayList<>();
        Map<String, Object> woEntity = new java.util.LinkedHashMap<>();
        woEntity.put("id", createdWo.id());
        woEntity.put("href", Tmf621TroubleTicketMapper.WORK_ORDER_HREF + createdWo.id());
        woEntity.put("role", "workOrder");
        woEntity.put("referredType", "WorkOrder");
        entities.add(woEntity);
        link.setRelatedEntity(entities);

        linkRepository.save(link);

        TroubleTicket created = mapper.toTroubleTicket(link);
        callbackClient.notifyTroubleTicketCreated(created, correlationId);

        // If TMF697/auto-assign already moved the WO to in_progress, sync ticket status now.
        if (createdWo.state() != null
                && ("inProgress".equalsIgnoreCase(createdWo.state())
                        || "in_progress".equalsIgnoreCase(createdWo.state()))) {
            link.setTmfStatus("inProgress");
            linkRepository.save(link);
            TroubleTicket inProgress = mapper.toTroubleTicket(link);
            callbackClient.notifyTroubleTicketStateChange(inProgress, correlationId);
            return inProgress;
        }
        return created;
    }

    private static void validateCreate(TroubleTicket request) {
        if (request == null) {
            throw new BusinessRuleViolationException("Trouble ticket body is required");
        }
        if (request.externalId() == null || request.externalId().isBlank()) {
            throw new BusinessRuleViolationException("externalId is required");
        }
        if (request.ticketType() == null || request.ticketType().isBlank()) {
            throw new BusinessRuleViolationException("ticketType is required");
        }
        if (request.description() == null || request.description().isBlank()) {
            throw new BusinessRuleViolationException("description is required");
        }
    }
}
