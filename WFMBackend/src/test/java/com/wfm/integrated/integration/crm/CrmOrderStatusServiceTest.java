package com.wfm.integrated.integration.crm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.wfm.integrated.integration.crm.domain.CrmIntegrationEventDocument;
import com.wfm.integrated.integration.crm.domain.CrmWorkOrderLinkDocument;
import com.wfm.integrated.integration.crm.repository.CrmIntegrationEventRepository;
import com.wfm.integrated.integration.crm.repository.CrmWorkOrderLinkRepository;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class CrmOrderStatusServiceTest {

    @Mock private CrmWorkOrderLinkRepository linkRepository;
    @Mock private CrmIntegrationEventRepository eventRepository;

    @InjectMocks private CrmOrderStatusService service;

    @Test
    void getOrderStatus_returnsLatestSyncFromOutboundEvents() {
        CrmWorkOrderLinkDocument link = new CrmWorkOrderLinkDocument();
        link.setCrmOrderId("CRM-1");
        link.setWorkOrderId("wo-1");
        when(linkRepository.findByCrmOrderId("CRM-1")).thenReturn(Optional.of(link));

        CrmIntegrationEventDocument createEvent = new CrmIntegrationEventDocument();
        createEvent.setDirection("outbound");
        createEvent.setEventType("workOrderCreateEvent");
        createEvent.setPayload(
                Map.of(
                        "event",
                        Map.of(
                                "workOrder",
                                Map.of("id", "wo-1", "externalId", "CRM-1", "state", "acknowledged"))));
        createEvent.setCreatedAt(Instant.parse("2026-07-01T10:00:00Z"));

        CrmIntegrationEventDocument completeEvent = new CrmIntegrationEventDocument();
        completeEvent.setDirection("outbound");
        completeEvent.setEventType("workOrderStateChangeEvent");
        completeEvent.setPayload(
                Map.of(
                        "event",
                        Map.of(
                                "workOrder",
                                Map.of("id", "wo-1", "externalId", "CRM-1", "state", "completed"))));
        completeEvent.setCreatedAt(Instant.parse("2026-07-01T12:00:00Z"));

        when(eventRepository.findByCrmOrderId("CRM-1")).thenReturn(List.of(completeEvent, createEvent));

        Map<String, Object> status = service.getOrderStatus("CRM-1");

        assertThat(status.get("syncStatus")).isEqualTo("completed");
        assertThat(status.get("fsmWorkOrderId")).isEqualTo("wo-1");
        assertThat(status.get("lastEventType")).isEqualTo("workOrderStateChangeEvent");
    }
}
