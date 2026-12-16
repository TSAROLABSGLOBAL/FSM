package com.wfm.integrated.notification.repository;

import com.wfm.integrated.common.util.IdGenerator;
import com.wfm.integrated.notification.domain.NotificationDocument;
import java.util.List;
import org.springframework.stereotype.Repository;

@Repository
public class NotificationRepository {

    private final NotificationSpringRepository jpa;

    public NotificationRepository(NotificationSpringRepository jpa) {
        this.jpa = jpa;
    }

    public NotificationDocument save(NotificationDocument doc) {
        if (doc.getId() == null || doc.getId().isBlank()) {
            doc.setId(IdGenerator.newId());
        }
        return jpa.save(doc);
    }

    public List<NotificationDocument> findForUser(String userId, boolean unreadOnly) {
        return jpa.findForUser(userId, unreadOnly);
    }

    public NotificationDocument findByUuid(String uuid) {
        return jpa.findByUuid(uuid).orElse(null);
    }

    public int markAllReadForUser(String userId) {
        return jpa.markAllReadForUser(userId);
    }

    public int deleteAllForUser(String userId) {
        return jpa.deleteAllForUser(userId);
    }
}
