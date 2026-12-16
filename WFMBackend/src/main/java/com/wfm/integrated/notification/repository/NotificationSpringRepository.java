package com.wfm.integrated.notification.repository;

import com.wfm.integrated.notification.domain.NotificationDocument;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface NotificationSpringRepository extends JpaRepository<NotificationDocument, String> {

    @Query(
            value =
                    """
                    SELECT * FROM notifications n
                    WHERE (n.recipient_id = :userId OR n.recipients @> to_jsonb(ARRAY[CAST(:userId AS text)]))
                    AND (:unreadOnly = false OR n.read_flag = false)
                    ORDER BY n.created_at DESC
                    """,
            nativeQuery = true)
    List<NotificationDocument> findForUser(
            @Param("userId") String userId, @Param("unreadOnly") boolean unreadOnly);

    @Query(
            value = "SELECT * FROM notifications n WHERE n.id = :uuid OR n.notification_uuid = :uuid LIMIT 1",
            nativeQuery = true)
    Optional<NotificationDocument> findByUuid(@Param("uuid") String uuid);

    @Modifying(clearAutomatically = true)
    @Query(
            value =
                    """
                    UPDATE notifications SET read_flag = true, updated_at = CURRENT_TIMESTAMP
                    WHERE recipient_id = :userId OR recipients @> to_jsonb(ARRAY[CAST(:userId AS text)])
                    """,
            nativeQuery = true)
    int markAllReadForUser(@Param("userId") String userId);

    @Modifying(clearAutomatically = true)
    @Query(
            value =
                    """
                    DELETE FROM notifications
                    WHERE recipient_id = :userId OR recipients @> to_jsonb(ARRAY[CAST(:userId AS text)])
                    """,
            nativeQuery = true)
    int deleteAllForUser(@Param("userId") String userId);
}
