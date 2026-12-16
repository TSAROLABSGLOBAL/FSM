package com.wfm.integrated.order.repository;

import com.wfm.integrated.common.util.IdGenerator;
import com.wfm.integrated.order.domain.ProcessRoutingRule;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

@Repository
public class ProcessRoutingRuleRepository {

    private final ProcessRoutingRuleSpringRepository jpa;

    public ProcessRoutingRuleRepository(ProcessRoutingRuleSpringRepository jpa) {
        this.jpa = jpa;
    }

    public List<ProcessRoutingRule> findAllEnabled() {
        return jpa.findAllByEnabledTrueOrderById();
    }

    public List<ProcessRoutingRule> findAll() {
        return jpa.findAll();
    }

    public Optional<ProcessRoutingRule> findById(String id) {
        return jpa.findById(id);
    }

    public ProcessRoutingRule save(ProcessRoutingRule rule) {
        if (rule.getId() == null || rule.getId().isBlank()) {
            rule.setId(IdGenerator.newId());
        }
        return jpa.save(rule);
    }

    public void delete(ProcessRoutingRule rule) {
        jpa.delete(rule);
    }
}
