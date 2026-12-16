package com.wfm.integrated.order.web;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.wfm.integrated.common.exception.ResourceNotFoundException;
import com.wfm.integrated.common.web.GlobalExceptionHandler;
import com.wfm.integrated.order.service.OrderService;
import com.wfm.integrated.testsupport.WebMvcTestSupport;
import com.wfm.integrated.order.web.dto.OrderResponseDto;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = OrderController.class)
@AutoConfigureMockMvc(addFilters = false)
@Import({GlobalExceptionHandler.class, WebMvcTestSupport.class})
class OrderControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private OrderService orderService;

    @Test
    void getOrder_returns200() throws Exception {
        when(orderService.getOrder("ord-1"))
                .thenReturn(new OrderResponseDto(
                        "ord-1",
                        "default",
                        "EXT-99",
                        "OSM",
                        Map.of(),
                        null,
                        null,
                        "medium",
                        null,
                        null,
                        "pending",
                        List.of(),
                        List.of(),
                        List.of(),
                        List.of(),
                        0,
                        0,
                        null,
                        Instant.parse("2026-01-01T00:00:00Z"),
                        Instant.parse("2026-01-01T00:00:00Z"),
                        null,
                        null,
                        null));
        mockMvc.perform(get("/orders/ord-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.external_id").value("EXT-99"));
    }

    @Test
    void getOrder_notFound_returns404ProblemDetail() throws Exception {
        when(orderService.getOrder("missing")).thenThrow(new ResourceNotFoundException("Order not found"));
        mockMvc.perform(get("/orders/missing"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.title").value("Not Found"))
                .andExpect(jsonPath("$.detail").value("Order not found"));
    }

    @Test
    void listOrders_returns200() throws Exception {
        when(orderService.listOrders("pending", "fiber", 0, 10))
                .thenReturn(List.of(new OrderResponseDto(
                        "ord-1",
                        "default",
                        "EXT-1",
                        "OSM",
                        Map.of(),
                        null,
                        null,
                        "medium",
                        null,
                        null,
                        "pending",
                        List.of(),
                        List.of(),
                        List.of(),
                        List.of(),
                        0,
                        0,
                        null,
                        Instant.parse("2026-01-01T00:00:00Z"),
                        Instant.parse("2026-01-01T00:00:00Z"),
                        null,
                        null,
                        null)));

        mockMvc.perform(get("/orders").param("status", "pending").param("search", "fiber"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].external_id").value("EXT-1"));

        verify(orderService).listOrders(eq("pending"), eq("fiber"), eq(0), eq(10));
    }

    @Test
    void listOrders_clampsLimitToMax1000() throws Exception {
        when(orderService.listOrders(isNull(), isNull(), eq(0), eq(1000))).thenReturn(List.of());

        mockMvc.perform(get("/orders").param("limit", "5000").param("skip", "-5"))
                .andExpect(status().isOk());

        verify(orderService).listOrders(isNull(), isNull(), eq(0), eq(1000));
    }
}
