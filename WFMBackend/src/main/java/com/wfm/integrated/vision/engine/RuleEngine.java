package com.wfm.integrated.vision.engine;

import com.wfm.integrated.vision.web.dto.ValidationRuleDto;

public interface RuleEngine {

    EngineType type();

    RuleResult evaluate(ValidationRuleDto rule, RuleEvaluationContext context);
}
