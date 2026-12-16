package com.wfm.integrated.notification.repository;

import com.wfm.integrated.common.util.IdGenerator;
import com.wfm.integrated.notification.domain.PushTokenDocument;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class PushTokenRepository {

    private final PushTokenSpringRepository jpa;

    public PushTokenRepository(PushTokenSpringRepository jpa) {
        this.jpa = jpa;
    }

    public PushTokenDocument save(PushTokenDocument doc) {
        if (doc.getId() == null || doc.getId().isBlank()) {
            doc.setId(IdGenerator.newId());
        }
        return jpa.save(doc);
    }

    @Transactional
    public void deactivateOtherTokens(String userId, String tenantId, String keepToken) {
        jpa.deactivateOtherTokens(userId, tenantId, keepToken);
    }

    public Optional<PushTokenDocument> findActiveToken(String userId, String tenantId, String expoToken) {
        return jpa.findFirstByUserIdAndTenantIdAndExpoPushTokenAndActiveTrue(userId, tenantId, expoToken);
    }

    @Transactional
    public void deactivateDuplicateActiveTokens(String userId, String tenantId, String expoToken, String keepId) {
        jpa.deactivateDuplicateActiveTokens(userId, tenantId, expoToken, keepId);
    }

    @Transactional
    public void deactivateAllForUser(String userId, String tenantId) {
        jpa.deactivateAllForUser(userId, tenantId);
    }

    public List<PushTokenDocument> findActiveForUsers(List<String> userIds, String tenantId) {
        return jpa.findActiveForUsers(userIds, tenantId);
    }
}
