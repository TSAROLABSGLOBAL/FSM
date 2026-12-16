package com.wfm.integrated.agent.repository;

import com.wfm.integrated.agent.domain.AiDecisionLogDocument;
import com.wfm.integrated.common.util.IdGenerator;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AiDecisionLogRepository extends JpaRepository<AiDecisionLogDocument, String> {

    default AiDecisionLogDocument saveNew(AiDecisionLogDocument doc) {
        if (doc.getId() == null) {
            doc.setId(IdGenerator.newId());
        }
        return save(doc);
    }

    @Query(
            """
            SELECT d FROM AiDecisionLogDocument d
            WHERE d.entityId = :entityId
            ORDER BY d.createdAt DESC
            """)
    List<AiDecisionLogDocument> findByEntityId(@Param("entityId") String entityId, org.springframework.data.domain.Pageable pageable);
}
