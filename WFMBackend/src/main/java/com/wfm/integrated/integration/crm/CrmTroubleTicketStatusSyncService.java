package com.wfm.integrated.integration.crm;

import com.wfm.integrated.integration.crm.domain.CrmTroubleTicketLinkDocument;
import com.wfm.integrated.integration.crm.repository.CrmTroubleTicketLinkRepository;
import com.wfm.integrated.integration.tmf621.Tmf621StateMapper;
import com.wfm.integrated.integration.tmf621.Tmf621TroubleTicketMapper;
import com.wfm.integrated.integration.tmf621.dto.Tmf621Dtos.TroubleTicket;
import java.util.Optional;
import org.springframework.stereotype.Service;

@Service
public class CrmTroubleTicketStatusSyncService {

    private final CrmTroubleTicketLinkRepository linkRepository;
    private final CrmTroubleTicketCallbackClient callbackClient;
    private final Tmf621TroubleTicketMapper mapper;

    public CrmTroubleTicketStatusSyncService(
            CrmTroubleTicketLinkRepository linkRepository,
            CrmTroubleTicketCallbackClient callbackClient,
            Tmf621TroubleTicketMapper mapper) {
        this.linkRepository = linkRepository;
        this.callbackClient = callbackClient;
        this.mapper = mapper;
    }

    public void onWorkOrderStatusChanged(String workOrderId, String internalStatus, String correlationId) {
        Optional<CrmTroubleTicketLinkDocument> linkOpt = linkRepository.findByWorkOrderId(workOrderId);
        if (linkOpt.isEmpty()) {
            return;
        }
        CrmTroubleTicketLinkDocument link = linkOpt.get();
        String ticketStatus = Tmf621StateMapper.fromWorkOrderInternalStatus(internalStatus);
        if (ticketStatus.equals(link.getTmfStatus())) {
            return;
        }
        link.setTmfStatus(ticketStatus);
        linkRepository.save(link);
        TroubleTicket ticket = mapper.toTroubleTicket(link);
        callbackClient.notifyTroubleTicketStateChange(ticket, correlationId);
    }
}
