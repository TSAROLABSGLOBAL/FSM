package com.wfm.integrated.integration.crm;

import com.wfm.integrated.integration.tmf621.dto.Tmf621Dtos.TroubleTicket;

public interface CrmTroubleTicketCallbackClient {

    void notifyTroubleTicketCreated(TroubleTicket ticket, String correlationId);

    void notifyTroubleTicketStateChange(TroubleTicket ticket, String correlationId);
}
