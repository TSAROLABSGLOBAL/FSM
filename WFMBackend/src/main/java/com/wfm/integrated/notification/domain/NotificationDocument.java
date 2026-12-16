package com.wfm.integrated.notification.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.Data;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Data
@Entity
@Table(name = "notifications")
public class NotificationDocument {

    @Id
    private String id;

    @Column(name = "notification_uuid")
    private String notificationUuid;

    @Column(name = "recipient_id")
    private String recipientId;

    @JdbcTypeCode(SqlTypes.JSON)
    private List<String> recipients = new ArrayList<>();

    private String event;
    private String title;
    private String message;

    @JdbcTypeCode(SqlTypes.JSON)
    private Map<String, Object> data = new HashMap<>();

    @JdbcTypeCode(SqlTypes.JSON)
    private List<String> channels = new ArrayList<>();

    @Column(name = "read_flag")
    private boolean read;

    @Column(name = "tenant_id")
    private String tenantId;

    @Column(name = "created_at")
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at")
    private Instant updatedAt;
}
