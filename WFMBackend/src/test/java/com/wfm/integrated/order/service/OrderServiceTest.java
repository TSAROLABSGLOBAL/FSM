package com.wfm.integrated.order.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wfm.integrated.common.exception.ResourceNotFoundException;
import com.wfm.integrated.order.domain.OrderDocument;
import com.wfm.integrated.order.repository.OrderRepository;
import com.wfm.integrated.order.web.dto.OrderCreateRequest;
import com.wfm.integrated.order.web.dto.OrderResponseDto;
import com.wfm.integrated.process.service.ProcessService;
import com.wfm.integrated.process.web.dto.ProcessWebDtos.ProcessExecutionRequest;
import com.wfm.integrated.process.web.dto.ProcessWebDtos.ProcessExecutionResponse;
import com.wfm.integrated.territory.TerritoryEnrichmentService;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class OrderServiceTest {

    @Mock
    private OrderRepository orderRepository;

    @Mock
    private ProcessService processService;

    @Mock
    private ProcessKeyResolver processKeyResolver;

    @Mock
    private TerritoryEnrichmentService territoryEnrichmentService;

    private OrderService orderService;

    @BeforeEach
    void setUp() {
        orderService =
                new OrderService(
                        orderRepository,
                        processService,
                        new ObjectMapper(),
                        processKeyResolver,
                        territoryEnrichmentService);
    }

    @Test
    void getOrder_found() {
        OrderDocument doc = new OrderDocument();
        doc.setId("abc123");
        doc.setExternalId("EXT-1");
        doc.setSource("OSM");
        doc.setStatus("pending");
        doc.setCreatedAt(Instant.parse("2026-01-01T00:00:00Z"));
        when(orderRepository.findById("abc123")).thenReturn(Optional.of(doc));

        OrderResponseDto dto = orderService.getOrder("abc123");
        assertThat(dto.externalId()).isEqualTo("EXT-1");
    }

    @Test
    void getOrder_missing_throws() {
        when(orderRepository.findById("missing")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> orderService.getOrder("missing"))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void listOrders_delegatesToRepository() {
        OrderDocument doc = new OrderDocument();
        doc.setId("1");
        doc.setExternalId("E1");
        when(orderRepository.findAll(null, null, 0, 10)).thenReturn(List.of(doc));
        assertThat(orderService.listOrders(null, null, 0, 10)).hasSize(1);
    }

    @Test
    void getOrder_mapsAllDtoFields() {
        OrderDocument doc = new OrderDocument();
        doc.setId("abc123");
        doc.setTenantId("tenant-a");
        doc.setExternalId("EXT-1");
        doc.setSource("OSM");
        doc.setPayload(java.util.Map.of("k", "v"));
        doc.setRawPayload("<xml/>");
        doc.setPayloadType("xml");
        doc.setPriority("high");
        doc.setDescription("Fiber install");
        doc.setCustomerId("cust-9");
        doc.setStatus("in_progress");
        doc.setTotalTasks(5);
        doc.setCompletedTasks(2);
        doc.setCreatedAt(Instant.parse("2026-01-01T00:00:00Z"));
        doc.setUpdatedAt(Instant.parse("2026-01-02T00:00:00Z"));
        doc.setCreatedBy("system");
        doc.setUpdatedBy("admin");
        when(orderRepository.findById("abc123")).thenReturn(Optional.of(doc));

        OrderResponseDto dto = orderService.getOrder("abc123");

        assertThat(dto.id()).isEqualTo("abc123");
        assertThat(dto.tenantId()).isEqualTo("tenant-a");
        assertThat(dto.externalId()).isEqualTo("EXT-1");
        assertThat(dto.source()).isEqualTo("OSM");
        assertThat(dto.payload()).containsEntry("k", "v");
        assertThat(dto.rawPayload()).isEqualTo("<xml/>");
        assertThat(dto.payloadType()).isEqualTo("xml");
        assertThat(dto.priority()).isEqualTo("high");
        assertThat(dto.description()).isEqualTo("Fiber install");
        assertThat(dto.customerId()).isEqualTo("cust-9");
        assertThat(dto.status()).isEqualTo("in_progress");
        assertThat(dto.totalTasks()).isEqualTo(5);
        assertThat(dto.completedTasks()).isEqualTo(2);
        assertThat(dto.createdBy()).isEqualTo("system");
        assertThat(dto.updatedBy()).isEqualTo("admin");
    }

    @Test
    void createOrder_fiberFeasibility_triggersAutoAssignProcessExecution() {
        when(processKeyResolver.resolveFromPayload(any())).thenReturn(Optional.of("fiber_feasibility_check"));
        when(processService.executeProcess(any(ProcessExecutionRequest.class), eq("default")))
                .thenReturn(
                        new ProcessExecutionResponse(
                                "proc-1", "exec-1", "in_progress", List.of("t1", "t2"), "ok"));

        when(orderRepository.save(any(OrderDocument.class)))
                .thenAnswer(
                        inv -> {
                            OrderDocument doc = inv.getArgument(0);
                            doc.setId("order-fiber-1");
                            if (doc.getCreatedAt() == null) {
                                doc.setCreatedAt(Instant.parse("2026-01-01T00:00:00Z"));
                            }
                            doc.setUpdatedAt(Instant.parse("2026-01-01T00:00:00Z"));
                            return doc;
                        });

        Map<String, Object> payload =
                Map.of(
                        "category", "fiber",
                        "serviceType", "broadband",
                        "serviceSubtype", "feasibility",
                        "location", Map.of("lat", 41.88, "lon", -87.63));

        orderService.createOrder(
                new OrderCreateRequest(
                        "EXT-FIBER",
                        "API",
                        payload,
                        null,
                        "JSON",
                        "high",
                        "Fiber feasibility",
                        "cust-1",
                        "default",
                        "pending"));

        verify(processService)
                .executeProcess(
                        argThat(
                                (ProcessExecutionRequest req) ->
                                        "fiber_feasibility_check".equals(req.processId())
                                                && "order-fiber-1".equals(req.orderId())
                                                && req.autoAssignTasks()
                                                && "high".equals(req.priority())),
                        eq("default"));
    }

    @Test
    void createOrder_unknownType_doesNotTriggerProcessExecution() {
        when(processKeyResolver.resolveFromPayload(any())).thenReturn(Optional.empty());
        OrderDocument saved = new OrderDocument();
        saved.setId("order-generic");
        saved.setTenantId("default");
        saved.setExternalId("EXT-GENERIC");
        saved.setStatus("pending");
        saved.setCreatedAt(Instant.parse("2026-01-01T00:00:00Z"));
        saved.setUpdatedAt(Instant.parse("2026-01-01T00:00:00Z"));
        when(orderRepository.save(any(OrderDocument.class))).thenReturn(saved);

        orderService.createOrder(
                new OrderCreateRequest(
                        "EXT-GENERIC",
                        "API",
                        Map.of("category", "unknown-vertical"),
                        null,
                        "JSON",
                        "medium",
                        "Generic order",
                        null,
                        "default",
                        "pending"));

        verify(processService, org.mockito.Mockito.never()).executeProcess(any(), any());
    }
}
