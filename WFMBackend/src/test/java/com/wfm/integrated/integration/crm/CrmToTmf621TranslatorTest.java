package com.wfm.integrated.integration.crm;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.wfm.integrated.common.exception.BusinessRuleViolationException;
import com.wfm.integrated.integration.tmf621.dto.Tmf621Dtos.TroubleTicket;
import java.util.Map;
import org.junit.jupiter.api.Test;

class CrmToTmf621TranslatorTest {

    private final CrmToTmf621Translator translator = new CrmToTmf621Translator();

    @Test
    void translate_defaultsTicketTypeToBroadbandOutage() {
        TroubleTicket ticket =
                translator.translate(
                        Map.of(
                                "crmTicketId", "CRM-TT-1",
                                "customerName", "Jane",
                                "description", "Outage"));
        assertEquals("BroadbandOutage", ticket.ticketType());
        assertEquals("CRM-TT-1", ticket.externalId());
    }

    @Test
    void translate_rejectsUnknownTicketType() {
        assertThrows(
                BusinessRuleViolationException.class,
                () ->
                        translator.translate(
                                Map.of("crmTicketId", "CRM-TT-1", "ticketType", "BillingDispute")));
    }

    @Test
    void translate_requiresCrmTicketId() {
        assertThrows(BusinessRuleViolationException.class, () -> translator.translate(Map.of()));
    }
}
