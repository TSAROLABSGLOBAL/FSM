package com.wfm.integrated.notification.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Data;

@Data
@Entity
@Table(name = "push_tokens")
public class PushTokenDocument {

    @Id
    private String id;

    @Column(name = "user_id")
    private String userId;

    @Column(name = "tenant_id")
    private String tenantId;

    @Column(name = "expo_push_token")
    private String expoPushToken;

    private String platform = "unknown";
    private boolean active = true;

    @Column(name = "updated_at")
    private Instant updatedAt = Instant.now();
}
