package com.wfm.integrated.integration.tmf621;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.wfm.integrated.integration.crm.CrmTroubleTicketCallbackClient;
import com.wfm.integrated.integration.crm.domain.CrmTroubleTicketLinkDocument;
import com.wfm.integrated.integration.crm.repository.CrmTroubleTicketLinkRepository;
import com.wfm.integrated.integration.tmf621.dto.Tmf621Dtos.TroubleTicket;
import com.wfm.integrated.integration.tmf697.Tmf697WorkOrderService;
import com.wfm.integrated.integration.tmf697.dto.Tmf697Dtos.WorkOrder;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class Tmf621TroubleTicketServiceTest {

    @Mock
    private TicketToTmf697Translator ticketToTmf697Translator;

    @Mock
    private Tmf697WorkOrderService workOrderService;

    @Mock
    private CrmTroubleTicketLinkRepository linkRepository;

    @Mock
    private CrmTroubleTicketCallbackClient callbackClient;

    private Tmf621TroubleTicketMapper mapper;
    private Tmf621TroubleTicketService service;

    @BeforeEach
    void setUp() {
        mapper = new Tmf621TroubleTicketMapper();
        service =
                new Tmf621TroubleTicketService(
                        ticketToTmf697Translator,
                        workOrderService,
                        linkRepository,
                        mapper,
                        callbackClient);
    }

    @Test
    void createFromCrm_triggersTmf697AndPersistsLink() {
        TroubleTicket request =
                new TroubleTicket(
                        null,
                        null,
                        "CRM-TT-1",
                        "Outage",
                        "Customer cannot connect",
                        "BroadbandOutage",
                        "Major",
                        "High",
                        null,
                        null,
                        null,
                        null,
                        List.of(),
                        List.of(),
                        List.of(),
                        List.of());
        WorkOrder tmf697 =
                new WorkOrder(
                        null,
                        null,
                        "repair",
                        "CRM-TT-1",
                        "2",
                        null,
                        null,
                        List.of(),
                        List.of());
        WorkOrder createdWo =
                new WorkOrder(
                        "wo-1",
                        "/tmf-api/workOrderManagement/v4/workOrder/wo-1",
                        "repair",
                        "CRM-TT-1",
                        "2",
                        "acknowledged",
                        null,
                        List.of(),
                        List.of());

        when(linkRepository.findByCrmTicketId("CRM-TT-1")).thenReturn(Optional.empty());
        when(linkRepository.findByExternalId("CRM-TT-1")).thenReturn(Optional.empty());
        when(ticketToTmf697Translator.translate(any())).thenReturn(tmf697);
        when(workOrderService.createFromCrm(eq("CRM-TT-1"), eq(tmf697), eq("default"), eq(true), any()))
                .thenReturn(createdWo);
        when(linkRepository.save(any()))
                .thenAnswer(
                        inv -> {
                            CrmTroubleTicketLinkDocument doc = inv.getArgument(0);
                            if (doc.getId() == null) {
                                doc.setId("link-1");
                            }
                            return doc;
                        });

        TroubleTicket created = service.createFromCrm("CRM-TT-1", request, "default", true, "corr-1");

        assertEquals("acknowledged", created.status());
        assertEquals("wo-1", created.relatedEntity().get(0).id());
        verify(workOrderService)
                .createFromCrm(eq("CRM-TT-1"), eq(tmf697), eq("default"), eq(true), eq("corr-1"));
        verify(callbackClient).notifyTroubleTicketCreated(any(), eq("corr-1"));

        ArgumentCaptor<CrmTroubleTicketLinkDocument> captor =
                ArgumentCaptor.forClass(CrmTroubleTicketLinkDocument.class);
        verify(linkRepository, atLeastOnce()).save(captor.capture());
        CrmTroubleTicketLinkDocument saved = captor.getAllValues().get(0);
        assertEquals("CRM-TT-1", saved.getCrmTicketId());
        assertEquals("wo-1", saved.getWorkOrderId());
    }
}
