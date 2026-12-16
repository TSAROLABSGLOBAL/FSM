package com.wfm.integrated.order.service;

import com.wfm.integrated.common.exception.ResourceNotFoundException;
import com.wfm.integrated.order.domain.ProcessRoutingRule;
import com.wfm.integrated.order.repository.ProcessRoutingRuleRepository;
import com.wfm.integrated.order.web.dto.ProcessRoutingRuleRequest;
import com.wfm.integrated.order.web.dto.ProcessRoutingRuleResponse;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import org.springframework.stereotype.Service;

@Service
public class ProcessRoutingRuleService {

    private final ProcessRoutingRuleRepository repository;

    public ProcessRoutingRuleService(ProcessRoutingRuleRepository repository) {
        this.repository = repository;
    }

    public List<ProcessRoutingRule> findAllEnabled() {
        return repository.findAllEnabled();
    }

    public List<ProcessRoutingRuleResponse> listAll() {
        return repository.findAll().stream().map(this::toResponse).toList();
    }

    public ProcessRoutingRuleResponse getById(String id) {
        return repository.findById(id)
                .map(this::toResponse)
                .orElseThrow(() -> new ResourceNotFoundException("ProcessRoutingRule not found: " + id));
    }

    public ProcessRoutingRuleResponse create(ProcessRoutingRuleRequest request) {
        ProcessRoutingRule rule = new ProcessRoutingRule();
        applyRequest(rule, request);
        rule.setCreatedAt(Instant.now());
        rule.setUpdatedAt(Instant.now());
        return toResponse(repository.save(rule));
    }

    public ProcessRoutingRuleResponse update(String id, ProcessRoutingRuleRequest request) {
        ProcessRoutingRule rule = repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("ProcessRoutingRule not found: " + id));
        applyRequest(rule, request);
        rule.setUpdatedAt(Instant.now());
        return toResponse(repository.save(rule));
    }

    public void delete(String id) {
        ProcessRoutingRule rule = repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("ProcessRoutingRule not found: " + id));
        repository.delete(rule);
    }

    private void applyRequest(ProcessRoutingRule rule, ProcessRoutingRuleRequest req) {
        rule.setOrderType(req.orderType());
        String processKey = req.processKey();
        if (processKey == null || processKey.isBlank()) {
            processKey = req.orderType() != null ? req.orderType().replace(':', '_') : null;
        }
        rule.setProcessKey(processKey);
        rule.setCategories(req.categories().toArray(String[]::new));
        rule.setServiceTypes(req.serviceTypes().toArray(String[]::new));
        rule.setSubtypes(req.subtypes().toArray(String[]::new));
        rule.setEnabled(req.enabled() == null || req.enabled());
    }

    private ProcessRoutingRuleResponse toResponse(ProcessRoutingRule rule) {
        return new ProcessRoutingRuleResponse(
                rule.getId(),
                rule.getOrderType(),
                rule.getProcessKey(),
                rule.getCategories() != null ? Arrays.asList(rule.getCategories()) : List.of(),
                rule.getServiceTypes() != null ? Arrays.asList(rule.getServiceTypes()) : List.of(),
                rule.getSubtypes() != null ? Arrays.asList(rule.getSubtypes()) : List.of(),
                rule.isEnabled(),
                rule.getCreatedAt(),
                rule.getUpdatedAt());
    }
}
