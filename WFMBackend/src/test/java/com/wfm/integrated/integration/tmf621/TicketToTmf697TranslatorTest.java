package com.wfm.integrated.integration.tmf621;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.wfm.integrated.common.exception.BusinessRuleViolationException;
import com.wfm.integrated.integration.tmf621.dto.Tmf621Dtos.RelatedParty;
import com.wfm.integrated.integration.tmf621.dto.Tmf621Dtos.RelatedPlace;
import com.wfm.integrated.integration.tmf621.dto.Tmf621Dtos.TroubleTicket;
import com.wfm.integrated.integration.tmf697.dto.Tmf697Dtos.WorkOrder;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class TicketToTmf697TranslatorTest {

    private final TicketToTmf697Translator translator = new TicketToTmf697Translator();

    @Test
    void translate_broadbandOutage_mapsWorkSpecification() {
        TroubleTicket ticket = sample("BroadbandOutage");
        WorkOrder wo = translator.translate(ticket);
        assertEquals("CRM-TT-1", wo.externalId());
        assertEquals("BroadbandOutage", wo.workOrderItem().get(0).work().workSpecification().name());
        assertTrue(wo.description().contains("cannot connect") || wo.description().contains("Broadband"));
    }

    @Test
    void translate_ontCpeFailure_supported() {
        WorkOrder wo = translator.translate(sample("OntCpeFailure"));
        assertEquals("OntCpeFailure", wo.workOrderItem().get(0).work().workSpecification().name());
    }

    @Test
    void translate_lineFiberFault_supported() {
        WorkOrder wo = translator.translate(sample("LineFiberFault"));
        assertEquals("LineFiberFault", wo.workOrderItem().get(0).work().workSpecification().name());
    }

    @Test
    void translate_unknownType_throws() {
        assertThrows(BusinessRuleViolationException.class, () -> translator.translate(sample("Unknown")));
    }

    private static TroubleTicket sample(String ticketType) {
        return new TroubleTicket(
                null,
                null,
                "CRM-TT-1",
                ticketType + " ticket",
                "Customer cannot connect",
                ticketType,
                "Major",
                "High",
                null,
                null,
                null,
                null,
                List.of(new RelatedParty("CUST-1", "Jane Doe", "Customer")),
                List.of(),
                List.of(
                        new RelatedPlace(
                                "AffectedSite",
                                "233 S Wacker Dr, Chicago",
                                Map.of("latitude", 41.87, "longitude", -87.63))),
                List.of());
    }
}
