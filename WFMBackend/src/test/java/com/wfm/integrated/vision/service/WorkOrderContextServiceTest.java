package com.wfm.integrated.vision.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.wfm.integrated.order.domain.OrderDocument;
import com.wfm.integrated.order.repository.OrderRepository;
import com.wfm.integrated.process.domain.TaskInstanceDocument;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class WorkOrderContextServiceTest {

    @Mock
    private OrderRepository orderRepository;

    private WorkOrderContextService workOrderContextService;

    @BeforeEach
    void setUp() {
        workOrderContextService = new WorkOrderContextService(orderRepository);
    }

    @Test
    void buildForTask_usesTaskLocationAndOrderMetadata() {
        TaskInstanceDocument task = new TaskInstanceDocument();
        task.setId("task-1");
        task.setOrderId("order-1");
        task.setProcessDefinitionKey("fiber_feasibility_check");
        task.setLocation(Map.of("lat", 41.944, "lng", -87.694, "address", "Chicago"));
        task.setScheduledStart(Instant.parse("2026-07-08T08:00:00Z"));
        task.setScheduledEnd(Instant.parse("2026-07-08T17:00:00Z"));

        OrderDocument order = new OrderDocument();
        order.setId("order-1");
        order.setExternalId("WFM-FIBR-2025-0008");
        order.setCustomerId("CUST-0008");
        order.setStatus("in_progress");
        when(orderRepository.findById("order-1")).thenReturn(Optional.of(order));

        Map<String, Object> context = workOrderContextService.buildForTask(task);

        assertThat(context.get("orderId")).isEqualTo("order-1");
        assertThat(context.get("externalId")).isEqualTo("WFM-FIBR-2025-0008");
        assertThat(context.get("processId")).isEqualTo("fiber_feasibility_check");
        @SuppressWarnings("unchecked")
        Map<String, Object> location = (Map<String, Object>) context.get("location");
        assertThat(location.get("latitude")).isEqualTo(41.944);
        assertThat(location.get("longitude")).isEqualTo(-87.694);
        @SuppressWarnings("unchecked")
        Map<String, Object> window = (Map<String, Object>) context.get("scheduledWindow");
        assertThat(window.get("start")).isEqualTo("2026-07-08T08:00:00Z");
        assertThat(window.get("end")).isEqualTo("2026-07-08T17:00:00Z");
    }

    @Test
    void buildForTask_fallsBackToOrderCreatedWindowWhenTaskScheduleMissing() {
        TaskInstanceDocument task = new TaskInstanceDocument();
        task.setOrderId("order-2");
        task.setLocation(Map.of("latitude", 17.435, "longitude", 78.456));

        OrderDocument order = new OrderDocument();
        order.setId("order-2");
        order.setCreatedAt(Instant.parse("2026-06-01T10:00:00Z"));
        order.setUpdatedAt(Instant.parse("2026-06-01T12:00:00Z"));
        when(orderRepository.findById("order-2")).thenReturn(Optional.of(order));

        Map<String, Object> context = workOrderContextService.buildForTask(task);

        @SuppressWarnings("unchecked")
        Map<String, Object> window = (Map<String, Object>) context.get("scheduledWindow");
        assertThat(window.get("start")).isEqualTo("2026-06-01T10:00:00Z");
        assertThat(window.get("end")).isEqualTo("2026-07-01T12:00:00Z");
    }
}
