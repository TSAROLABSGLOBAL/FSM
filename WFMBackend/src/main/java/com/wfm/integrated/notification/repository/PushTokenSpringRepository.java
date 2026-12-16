package com.wfm.integrated.notification.repository;

import com.wfm.integrated.notification.domain.PushTokenDocument;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface PushTokenSpringRepository extends JpaRepository<PushTokenDocument, String> {

    @Modifying(clearAutomatically = true)
    @Query(
            "UPDATE PushTokenDocument p SET p.active = false, p.updatedAt = CURRENT_TIMESTAMP"
                    + " WHERE p.userId = :userId AND p.tenantId = :tenantId AND p.active = true"
                    + " AND p.expoPushToken <> :keepToken")
    void deactivateOtherTokens(
            @Param("userId") String userId,
            @Param("tenantId") String tenantId,
            @Param("keepToken") String keepToken);

    Optional<PushTokenDocument> findFirstByUserIdAndTenantIdAndExpoPushTokenAndActiveTrue(
            String userId, String tenantId, String expoPushToken);

    @Modifying(clearAutomatically = true)
    @Query(
            "UPDATE PushTokenDocument p SET p.active = false, p.updatedAt = CURRENT_TIMESTAMP"
                    + " WHERE p.userId = :userId AND p.tenantId = :tenantId AND p.active = true"
                    + " AND p.expoPushToken = :expoPushToken AND p.id <> :keepId")
    void deactivateDuplicateActiveTokens(
            @Param("userId") String userId,
            @Param("tenantId") String tenantId,
            @Param("expoPushToken") String expoPushToken,
            @Param("keepId") String keepId);

    @Modifying(clearAutomatically = true)
    @Query(
            "UPDATE PushTokenDocument p SET p.active = false, p.updatedAt = CURRENT_TIMESTAMP"
                    + " WHERE p.userId = :userId AND p.tenantId = :tenantId")
    void deactivateAllForUser(@Param("userId") String userId, @Param("tenantId") String tenantId);

    @Query(
            "SELECT p FROM PushTokenDocument p WHERE p.userId IN :userIds AND p.active = true"
                    + " AND (p.tenantId = :tenantId OR p.tenantId IS NULL)")
    List<PushTokenDocument> findActiveForUsers(
            @Param("userIds") List<String> userIds, @Param("tenantId") String tenantId);
}
