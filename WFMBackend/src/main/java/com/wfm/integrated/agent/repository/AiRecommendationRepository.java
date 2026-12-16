package com.wfm.integrated.agent.repository;

import com.wfm.integrated.agent.domain.AiRecommendationDocument;
import com.wfm.integrated.common.util.IdGenerator;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AiRecommendationRepository extends JpaRepository<AiRecommendationDocument, String> {

    default AiRecommendationDocument saveNew(AiRecommendationDocument doc) {
        if (doc.getId() == null) {
            doc.setId(IdGenerator.newId());
        }
        return save(doc);
    }

    List<AiRecommendationDocument> findByEntityTypeAndEntityIdOrderByRankAsc(String entityType, String entityId);

    List<AiRecommendationDocument> findByBatchIdOrderByRankAsc(String batchId);

    List<AiRecommendationDocument> findByEntityTypeAndEntityIdAndStatusOrderByRankAsc(
            String entityType, String entityId, String status);
}
