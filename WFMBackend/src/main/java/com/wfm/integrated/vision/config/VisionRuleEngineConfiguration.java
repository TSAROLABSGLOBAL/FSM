package com.wfm.integrated.vision.config;

import com.wfm.integrated.vision.engine.EngineType;
import com.wfm.integrated.vision.engine.ExpressionEvaluator;
import com.wfm.integrated.vision.engine.ExpressionRuleEngine;
import com.wfm.integrated.vision.engine.RuleEngine;
import com.wfm.integrated.vision.engine.RuleEngineRegistry;
import java.util.ArrayList;
import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class VisionRuleEngineConfiguration {

    @Bean
    RuleEngineRegistry ruleEngineRegistry(ExpressionEvaluator expressionEvaluator) {
        List<RuleEngine> engines = new ArrayList<>();
        for (EngineType type : EngineType.values()) {
            if (type == EngineType.FRAUD_AI) {
                continue;
            }
            engines.add(new ExpressionRuleEngine(type, expressionEvaluator));
        }
        return new RuleEngineRegistry(engines);
    }
}
