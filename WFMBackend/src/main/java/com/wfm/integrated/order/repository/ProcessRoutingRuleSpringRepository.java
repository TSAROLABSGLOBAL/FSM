package com.wfm.integrated.order.repository;

import com.wfm.integrated.order.domain.ProcessRoutingRule;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProcessRoutingRuleSpringRepository extends JpaRepository<ProcessRoutingRule, String> {

    List<ProcessRoutingRule> findAllByEnabledTrueOrderById();
}
