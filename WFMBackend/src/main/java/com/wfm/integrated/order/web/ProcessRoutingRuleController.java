package com.wfm.integrated.order.web;

import com.wfm.integrated.order.service.ProcessRoutingRuleService;
import com.wfm.integrated.order.web.dto.ProcessRoutingRuleRequest;
import com.wfm.integrated.order.web.dto.ProcessRoutingRuleResponse;
import jakarta.validation.Valid;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/process-routing-rules")
public class ProcessRoutingRuleController {

    private static final Logger log = LoggerFactory.getLogger(ProcessRoutingRuleController.class);

    private final ProcessRoutingRuleService service;

    public ProcessRoutingRuleController(ProcessRoutingRuleService service) {
        this.service = service;
    }

    @GetMapping
    public List<ProcessRoutingRuleResponse> listAll() {
        return service.listAll();
    }

    @GetMapping("/{id}")
    public ProcessRoutingRuleResponse getById(@PathVariable String id) {
        return service.getById(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ProcessRoutingRuleResponse create(@Valid @RequestBody ProcessRoutingRuleRequest request) {
        log.info("POST /process-routing-rules order_type={}", request.orderType());
        return service.create(request);
    }

    @PutMapping("/{id}")
    public ProcessRoutingRuleResponse update(
            @PathVariable String id, @Valid @RequestBody ProcessRoutingRuleRequest request) {
        log.info("PUT /process-routing-rules/{} order_type={}", id, request.orderType());
        return service.update(id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable String id) {
        log.info("DELETE /process-routing-rules/{}", id);
        service.delete(id);
    }
}
