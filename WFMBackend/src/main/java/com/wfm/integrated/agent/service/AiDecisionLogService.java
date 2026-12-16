package com.wfm.integrated.agent.service;

import com.wfm.integrated.agent.config.AiProperties;
import com.wfm.integrated.agent.domain.AiDecisionLogDocument;
import com.wfm.integrated.agent.repository.AiDecisionLogRepository;
import java.util.List;
import java.util.Map;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

@Service
public class AiDecisionLogService {

    private final AiDecisionLogRepository repository;
    private final AiProperties aiProperties;

    public AiDecisionLogService(AiDecisionLogRepository repository, AiProperties aiProperties) {
        this.repository = repository;
        this.aiProperties = aiProperties;
    }

    public AiDecisionLogDocument logDecision(
            String tenantId,
            String entityType,
            String entityId,
            Map<String, Object> requestContext,
            Map<String, Object> heuristicResult,
            Map<String, Object> agentResult,
            long latencyMs,
            String userAction,
            String userId) {
        AiDecisionLogDocument doc = new AiDecisionLogDocument();
        doc.setTenantId(tenantId);
        doc.setEntityType(entityType);
        doc.setEntityId(entityId);
        doc.setMode(aiProperties.mode().name());
        doc.setRequestContext(requestContext != null ? requestContext : Map.of());
        doc.setHeuristicResult(heuristicResult);
        doc.setAgentResult(agentResult);
        doc.setLatencyMs(latencyMs);
        doc.setUserAction(userAction);
        doc.setUserId(userId);
        return repository.saveNew(doc);
    }

    public List<AiDecisionLogDocument> listForEntity(String entityId, int limit) {
        return repository.findByEntityId(entityId, PageRequest.of(0, limit));
    }
}
