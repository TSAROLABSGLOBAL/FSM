package com.wfm.integrated.order.web;

import com.wfm.integrated.common.exception.ResourceNotFoundException;
import com.wfm.integrated.order.service.OrderService;
import com.wfm.integrated.order.web.dto.OrderCreateRequest;
import com.wfm.integrated.order.web.dto.OrderResponseDto;
import com.wfm.integrated.order.web.dto.OrderUpdateRequest;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping
public class OrderController {

    private static final Logger log = LoggerFactory.getLogger(OrderController.class);

    private final OrderService orderService;

    public OrderController(OrderService orderService) {
        this.orderService = orderService;
    }

    @PostMapping("/orders")
    @ResponseStatus(HttpStatus.CREATED)
    public OrderResponseDto createOrder(@Valid @RequestBody OrderCreateRequest request) {
        log.info("POST /orders external_id={}", request.externalId());
        return orderService.createOrder(request);
    }

    @GetMapping("/orders/{orderId}")
    public OrderResponseDto getOrder(@PathVariable String orderId) {
        log.info("GET /orders/{}", orderId);
        return orderService.getOrder(orderId);
    }

    @GetMapping("/orders/{orderId}/details")
    public Map<String, Object> getOrderDetails(@PathVariable String orderId) {
        log.info("GET /orders/{}/details", orderId);
        return orderService.getOrderWithDetails(orderId);
    }

    @PostMapping("/orders/{orderId}/refresh-progress")
    public OrderResponseDto refreshOrderProgress(@PathVariable String orderId) {
        log.info("POST /orders/{}/refresh-progress", orderId);
        return orderService.refreshOrderProgress(orderId);
    }

    @PutMapping("/orders/{orderId}")
    public OrderResponseDto updateOrder(
            @PathVariable String orderId, @RequestBody OrderUpdateRequest request) {
        log.info("PUT /orders/{}", orderId);
        return orderService
                .updateOrder(orderId, request)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found"));
    }

    @GetMapping("/orders")
    public List<OrderResponseDto> listOrders(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "0") int skip,
            @RequestParam(defaultValue = "10") int limit) {
        int boundedLimit = Math.min(Math.max(limit, 1), 1000);
        log.info("GET /orders status={} limit={}", status, boundedLimit);
        return orderService.listOrders(status, search, Math.max(skip, 0), boundedLimit);
    }
}
