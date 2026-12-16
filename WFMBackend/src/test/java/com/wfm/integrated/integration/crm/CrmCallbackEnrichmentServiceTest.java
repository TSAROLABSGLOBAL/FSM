package com.wfm.integrated.integration.crm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.wfm.integrated.config.CrmIntegrationProperties;
import com.wfm.integrated.integration.crm.domain.CrmWorkOrderLinkDocument;
import com.wfm.integrated.integration.crm.repository.CrmIntegrationEventRepository;
import com.wfm.integrated.integration.crm.repository.CrmWorkOrderLinkRepository;
import com.wfm.integrated.inventory.domain.AssetReservationDocument;
import com.wfm.integrated.inventory.repository.AssetReservationRepository;
import com.wfm.integrated.order.domain.OrderDocument;
import com.wfm.integrated.order.repository.OrderRepository;
import com.wfm.integrated.process.domain.TaskInstanceDocument;
import com.wfm.integrated.process.repository.TaskInstanceRepository;
import com.wfm.integrated.task.domain.TaskDocumentDocument;
import com.wfm.integrated.task.repository.TaskDocumentRepository;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class CrmCallbackEnrichmentServiceTest {

    @Mock
    private OrderRepository orderRepository;

    @Mock
    private TaskInstanceRepository taskRepository;

    @Mock
    private TaskDocumentRepository documentRepository;

    @Mock
    private AssetReservationRepository reservationRepository;

    private CrmCallbackEnrichmentService service;

    @BeforeEach
    void setUp() {
        CrmIntegrationProperties props =
                new CrmIntegrationProperties(
                        "http://localhost/cb", true, null, null, null, true, "generic");
        service =
                new CrmCallbackEnrichmentService(
                        props,
                        orderRepository,
                        taskRepository,
                        documentRepository,
                        reservationRepository);
    }

    @Test
    void buildExtensions_aggregatesAuditInventoryReservationsAndDocuments() {
        OrderDocument order = new OrderDocument();
        order.setId("wo-1");
        order.setTenantId("default");
        when(orderRepository.findById("wo-1")).thenReturn(Optional.of(order));

        TaskInstanceDocument task = new TaskInstanceDocument();
        task.setId("t1");
        task.setName("Install");
        task.setNotes("Done on site");
        task.setOperationalPhase("completed");
        Map<String, Object> output = new HashMap<>();
        output.put("evidence_audit", Map.of("decision", "PASS", "confidence_score", 0.9));
        output.put("manual_audit", Map.of("decision", "approved"));
        output.put("inventory_sync", Map.of("status", "synced"));
        output.put(
                "closure_hold",
                Map.of("reason_codes", List.of("ASSETS_NOT_RECONCILED"), "message", "held"));
        task.setOutputData(output);
        when(taskRepository.findByOrderIdAndTenantId("wo-1", "default")).thenReturn(List.of(task));

        AssetReservationDocument res = new AssetReservationDocument();
        res.setId("r1");
        res.setReservationNumber("WFM-1");
        res.setExternalResourceId("stub-ont-001");
        res.setStatus("consumed");
        res.setSyncStatus("synced");
        when(reservationRepository.findByTaskIdOrderByCreatedAtDesc("t1")).thenReturn(List.of(res));

        TaskDocumentDocument doc = new TaskDocumentDocument();
        doc.setId("d1");
        doc.setTaskId("t1");
        doc.setFilename("photo.jpg");
        doc.setDocumentType("photo");
        doc.setProvider("local");
        when(documentRepository.findByTaskIdOrderByCreatedAtAsc("t1")).thenReturn(List.of(doc));

        Map<String, Object> ext = service.buildExtensions("wo-1", "completed");
        assertThat(ext.get("vendor")).isEqualTo("generic");
        assertThat(ext.get("operationalPhase")).isEqualTo("completed");
        assertThat(ext.get("completionSummary")).asString().contains("Done on site");
        assertThat(ext.get("closureCode")).isEqualTo("ASSETS_NOT_RECONCILED");
        assertThat(ext.get("evidenceAudit")).isInstanceOf(Map.class);
        assertThat(ext.get("manualAudit")).isInstanceOf(Map.class);
        assertThat(ext.get("inventorySync")).isInstanceOf(Map.class);
        assertThat(ext.get("reservationIds")).asList().hasSize(1);
        assertThat(ext.get("documentRefs")).asList().hasSize(1);
    }

    @Test
    void buildExtensions_includesTerritoryFromOrderPayload() {
        OrderDocument order = new OrderDocument();
        order.setId("wo-1");
        order.setTenantId("default");
        Map<String, Object> payload = new HashMap<>();
        payload.put(
                "territory",
                Map.of(
                        "countryCode",
                        "US",
                        "stateCode",
                        "IL",
                        "cityName",
                        "Chicago",
                        "branchCode",
                        "CHI-SOUTH",
                        "areaCode",
                        "CHI-SW",
                        "regionCode",
                        "US-IL"));
        order.setPayload(payload);
        when(orderRepository.findById("wo-1")).thenReturn(Optional.of(order));
        when(taskRepository.findByOrderIdAndTenantId("wo-1", "default")).thenReturn(List.of());

        Map<String, Object> ext = service.buildExtensions("wo-1", "in_progress");

        @SuppressWarnings("unchecked")
        Map<String, Object> territory = (Map<String, Object>) ext.get("territory");
        assertThat(territory).containsEntry("stateCode", "IL").containsEntry("regionCode", "US-IL");
    }
}

@ExtendWith(MockitoExtension.class)
class CrmStatusSyncServiceEnrichmentTest {

    @Mock
    private CrmCallbackClient callbackClient;

    @Mock
    private CrmWorkOrderLinkRepository linkRepository;

    @Mock
    private CrmIntegrationEventRepository eventRepository;

    @Mock
    private OrderRepository orderRepository;

    @Mock
    private CrmTroubleTicketStatusSyncService troubleTicketStatusSyncService;

    @Mock
    private CrmCallbackEnrichmentService enrichmentService;

    private CrmStatusSyncService syncService;

    @BeforeEach
    void setUp() {
        syncService =
                new CrmStatusSyncService(
                        callbackClient,
                        linkRepository,
                        eventRepository,
                        orderRepository,
                        troubleTicketStatusSyncService,
                        enrichmentService);
    }

    @Test
    void onOrderStatusChanged_sendsEnrichedExtensions() {
        OrderDocument order = new OrderDocument();
        order.setId("wo-1");
        order.setExternalId("CRM-1");
        order.setOperationalPhase("completed");
        when(orderRepository.findById("wo-1")).thenReturn(Optional.of(order));

        CrmWorkOrderLinkDocument link = new CrmWorkOrderLinkDocument();
        link.setCrmOrderId("CRM-1");
        link.setWorkOrderId("wo-1");
        when(linkRepository.findByWorkOrderId("wo-1")).thenReturn(Optional.of(link));
        when(enrichmentService.buildExtensions(eq("wo-1"), eq("completed")))
                .thenReturn(Map.of("vendor", "generic", "operationalPhase", "completed"));

        syncService.onOrderStatusChanged("wo-1", "completed", "corr-1");

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> extCaptor = ArgumentCaptor.forClass(Map.class);
        verify(callbackClient)
                .notifyWorkOrderStateChange(
                        eq("wo-1"),
                        eq("CRM-1"),
                        eq("CRM-1"),
                        eq("completed"),
                        eq("corr-1"),
                        extCaptor.capture());
        assertThat(extCaptor.getValue()).containsEntry("operationalPhase", "completed");
    }

    @Test
    void onOperationalMilestone_skipsWithoutCrmLink() {
        when(linkRepository.findByWorkOrderId("wo-1")).thenReturn(Optional.empty());
        syncService.onOperationalMilestone("wo-1", "assets_reserved", null);
        verify(callbackClient, org.mockito.Mockito.never())
                .notifyWorkOrderStateChange(any(), any(), any(), any(), any(), any());
    }

    @Test
    void onOperationalMilestone_emitsInProgressWithPhaseExtension() {
        CrmWorkOrderLinkDocument link = new CrmWorkOrderLinkDocument();
        link.setCrmOrderId("CRM-1");
        link.setWorkOrderId("wo-1");
        when(linkRepository.findByWorkOrderId("wo-1")).thenReturn(Optional.of(link));
        when(eventRepository.findByCrmOrderId("CRM-1")).thenReturn(List.of());

        OrderDocument order = new OrderDocument();
        order.setId("wo-1");
        order.setExternalId("CRM-1");
        when(orderRepository.findById("wo-1")).thenReturn(Optional.of(order));
        when(enrichmentService.buildExtensions(eq("wo-1"), eq("assets_reserved")))
                .thenReturn(Map.of("operationalPhase", "assets_reserved", "vendor", "generic"));

        syncService.onOperationalMilestone("wo-1", "assets_reserved", null);

        verify(callbackClient)
                .notifyWorkOrderStateChange(
                        eq("wo-1"),
                        eq("CRM-1"),
                        eq("CRM-1"),
                        eq("acknowledged"),
                        isNull(),
                        eq(Map.of("operationalPhase", "assets_reserved", "vendor", "generic")));
    }
}
