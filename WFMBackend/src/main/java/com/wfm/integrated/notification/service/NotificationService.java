package com.wfm.integrated.notification.service;

import com.wfm.integrated.common.exception.ResourceNotFoundException;
import com.wfm.integrated.common.util.IdGenerator;
import com.wfm.integrated.notification.config.NotificationProperties;
import com.wfm.integrated.notification.domain.NotificationDocument;
import com.wfm.integrated.notification.domain.PushTokenDocument;
import com.wfm.integrated.notification.repository.NotificationRepository;
import com.wfm.integrated.notification.repository.PushTokenRepository;
import com.wfm.integrated.vendor.domain.TechnicianDocument;
import com.wfm.integrated.vendor.repository.TechnicianRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class NotificationService {

    private static final Logger log = LoggerFactory.getLogger(NotificationService.class);
    private static final List<String> EXPO_PUSH_TOKEN_PREFIXES = List.of("ExponentPushToken", "ExpoPushToken");

    private final NotificationRepository notificationRepository;
    private final PushTokenRepository pushTokenRepository;
    private final TechnicianRepository technicianRepository;
    private final NotificationProperties properties;
    private final ExpoPushSender expoPushSender;

    public NotificationService(
            NotificationRepository notificationRepository,
            PushTokenRepository pushTokenRepository,
            TechnicianRepository technicianRepository,
            NotificationProperties properties,
            ExpoPushSender expoPushSender) {
        this.notificationRepository = notificationRepository;
        this.pushTokenRepository = pushTokenRepository;
        this.technicianRepository = technicianRepository;
        this.properties = properties;
        this.expoPushSender = expoPushSender;
    }

    public boolean isInternalKeyValid(String key) {
        String expected = properties.internalApiKey();
        return expected != null && !expected.isBlank() && expected.equals(key);
    }

    public Map<String, Object> send(
            String event, List<String> recipients, Map<String, Object> data, List<String> channels, String tenantId) {
        List<String> channelList =
                channels != null && !channels.isEmpty() ? channels : List.of("in_app");
        String notificationId = UUID.randomUUID().toString();
        Map<String, Object> dispatchData = new HashMap<>(data != null ? data : Map.of());
        dispatchData.putIfAbsent("tenant_id", tenantId);
        dispatchData.put("notification_id", notificationId);

        Map<String, Object> results = new LinkedHashMap<>();
        for (String channel : channelList) {
            if ("in_app".equals(channel)) {
                results.put("in_app", sendInApp(event, recipients, dispatchData, tenantId));
            } else if ("push".equals(channel)) {
                results.put("push", sendPush(event, recipients, dispatchData, tenantId));
            } else if ("email".equals(channel)) {
                results.put("email", Map.of("status", "skipped", "reason", "email disabled in monolith dev"));
            } else {
                results.put(channel, Map.of("status", "skipped", "reason", "unknown channel"));
            }
        }
        return Map.of(
                "notification_id", notificationId,
                "recipients_count", recipients.size(),
                "channels", channelList,
                "status", "sent",
                "results", results);
    }

    public void notifyTaskAssigned(String technicianId, String taskId, String taskTitle, String tenantId) {
        if (technicianId == null || technicianId.isBlank()) {
            return;
        }
        Map<String, Object> data = new HashMap<>();
        data.put("assigned_to", technicianId);
        data.put("task_id", taskId);
        data.put("task_title", taskTitle != null ? taskTitle : taskId);
        data.put("tenant_id", tenantId);
        try {
            send("task_assigned", List.of(technicianId), data, List.of("in_app", "push"), tenantId);
        } catch (Exception ex) {
            log.warn("notifyTaskAssigned failed for task {}: {}", taskId, ex.getMessage());
        }
    }

    public void notifyTaskUnassigned(String technicianId, String taskId, String taskTitle, String tenantId) {
        if (technicianId == null || technicianId.isBlank()) {
            return;
        }
        Map<String, Object> data = new HashMap<>();
        data.put("assigned_to", technicianId);
        data.put("task_id", taskId);
        data.put("task_title", taskTitle != null ? taskTitle : taskId);
        data.put("tenant_id", tenantId);
        try {
            send("task_unassigned", List.of(technicianId), data, List.of("in_app", "push"), tenantId);
        } catch (Exception ex) {
            log.warn("notifyTaskUnassigned failed for task {}: {}", taskId, ex.getMessage());
        }
    }

    /** Escalate a rejected task that could not be auto-reassigned to dispatcher recipients. */
    public void notifyRejectEscalation(
            List<String> recipientIds, String taskId, String taskTitle, String tenantId, String detail) {
        if (recipientIds == null || recipientIds.isEmpty()) {
            return;
        }
        Map<String, Object> data = new HashMap<>();
        data.put("task_id", taskId);
        data.put("task_title", taskTitle != null ? taskTitle : taskId);
        data.put("tenant_id", tenantId);
        data.put("title", "Task needs dispatcher");
        data.put(
                "message",
                detail != null && !detail.isBlank()
                        ? detail
                        : "A technician rejected task '" + (taskTitle != null ? taskTitle : taskId)
                                + "' and no replacement could be auto-assigned.");
        try {
            send("task_reject_escalation", recipientIds, data, List.of("in_app"), tenantId);
        } catch (Exception ex) {
            log.warn("notifyRejectEscalation failed for task {}: {}", taskId, ex.getMessage());
        }
    }

    /** Notify assigned technician of a manual audit decision (approve / reject / retake). */
    public void notifyManualAuditDecision(
            String technicianId,
            String taskId,
            String taskTitle,
            String tenantId,
            String decision,
            String reason) {
        if (technicianId == null || technicianId.isBlank()) {
            return;
        }
        Map<String, Object> data = new HashMap<>();
        data.put("task_id", taskId);
        data.put("task_title", taskTitle != null ? taskTitle : taskId);
        data.put("tenant_id", tenantId);
        data.put("decision", decision);
        data.put("reason", reason);
        data.put("title", "Evidence audit update");
        String label =
                "approved".equals(decision)
                        ? "approved — you may complete the task"
                        : "rejected".equals(decision)
                                ? "rejected"
                                : "requested a photo retake";
        data.put(
                "message",
                "Manual audit "
                        + label
                        + " for '"
                        + (taskTitle != null ? taskTitle : taskId)
                        + "'"
                        + (reason != null && !reason.isBlank() ? ": " + reason : ""));
        try {
            send("manual_audit_decision", List.of(technicianId), data, List.of("in_app", "push"), tenantId);
        } catch (Exception ex) {
            log.warn("notifyManualAuditDecision failed for task {}: {}", taskId, ex.getMessage());
        }
    }

    private Map<String, Object> sendInApp(
            String event, List<String> recipients, Map<String, Object> data, String tenantId) {
        List<String> expanded = expandRecipientUserIds(recipients, data);
        if (expanded.isEmpty()) {
            expanded = recipients != null ? recipients : List.of();
        }
        List<String> uniqueRecipients = dedupeRecipients(expanded);
        for (String recipientId : uniqueRecipients) {
            NotificationDocument doc = new NotificationDocument();
            doc.setNotificationUuid(UUID.randomUUID().toString());
            doc.setId(IdGenerator.newId());
            doc.setRecipientId(recipientId);
            doc.setRecipients(new ArrayList<>(uniqueRecipients));
            doc.setEvent(event);
            doc.setTitle(titleFor(event, data));
            doc.setMessage(messageFor(event, data));
            doc.setData(data != null ? new HashMap<>(data) : new HashMap<>());
            doc.setChannels(List.of("in_app"));
            doc.setTenantId(tenantId);
            doc.setRead(false);
            doc.setCreatedAt(Instant.now());
            notificationRepository.save(doc);
        }
        return Map.of("status", "sent", "recipients", uniqueRecipients);
    }

    private Map<String, Object> sendPush(
            String event, List<String> recipients, Map<String, Object> data, String tenantId) {
        List<String> userIds = expandRecipientUserIds(recipients, data);
        if (userIds.isEmpty()) {
            return Map.of("status", "no_tokens", "recipients", recipients);
        }
        List<PushTokenDocument> tokens = pushTokenRepository.findActiveForUsers(userIds, tenantId);
        if (tokens.isEmpty()) {
            return Map.of("status", "no_tokens", "recipients", recipients);
        }
        return expoPushSender.send(
                event, titleFor(event, data), messageFor(event, data), data, tokens);
    }

    private List<String> expandRecipientUserIds(List<String> recipients, Map<String, Object> data) {
        Set<String> seen = new LinkedHashSet<>();
        List<String> ordered = new ArrayList<>();
        if (recipients != null) {
            for (String recipient : recipients) {
                addRecipientId(recipient, seen, ordered);
            }
        }
        if (data != null) {
            Object assigned = data.get("assigned_to");
            if (assigned instanceof String assignedStr && !assignedStr.isBlank()) {
                addRecipientId(assignedStr, seen, ordered);
            }
        }
        for (String id : new ArrayList<>(ordered)) {
            technicianRepository
                    .findById(id)
                    .or(() -> technicianRepository.findByEmailIgnoreCaseAndStatus(id, "active"))
                    .ifPresent(
                            tech -> {
                                addRecipientId(tech.getId(), seen, ordered);
                                if (tech.getEmail() != null && !tech.getEmail().isBlank()) {
                                    addRecipientId(tech.getEmail(), seen, ordered);
                                }
                            });
            if (id.contains("@")) {
                technicianRepository
                        .findByEmailIgnoreCaseAndStatus(id, "active")
                        .map(TechnicianDocument::getId)
                        .ifPresent(techId -> addRecipientId(techId, seen, ordered));
            }
        }
        return ordered;
    }

    private static void addRecipientId(String recipient, Set<String> seen, List<String> ordered) {
        if (recipient == null || recipient.isBlank() || seen.contains(recipient)) {
            return;
        }
        seen.add(recipient);
        ordered.add(recipient);
    }

    private static List<String> dedupeRecipients(List<String> recipients) {
        Set<String> seen = new LinkedHashSet<>();
        List<String> unique = new ArrayList<>();
        for (String recipient : recipients) {
            if (recipient != null && !recipient.isBlank() && seen.add(recipient)) {
                unique.add(recipient);
            }
        }
        return unique;
    }

    public Map<String, Object> registerPushToken(String userId, String tenantId, String expoToken, String platform) {
        String normalized = expoToken != null ? expoToken.strip() : "";
        if (!isValidExpoPushToken(normalized)) {
            return Map.of("status", "rejected", "reason", "Invalid expo_push_token format");
        }
        pushTokenRepository.deactivateOtherTokens(userId, tenantId, normalized);
        PushTokenDocument doc = pushTokenRepository
                .findActiveToken(userId, tenantId, normalized)
                .orElseGet(PushTokenDocument::new);
        doc.setUserId(userId);
        doc.setTenantId(tenantId);
        doc.setExpoPushToken(normalized);
        doc.setPlatform(platform != null ? platform.toLowerCase() : "unknown");
        doc.setActive(true);
        doc.setUpdatedAt(Instant.now());
        PushTokenDocument saved = pushTokenRepository.save(doc);
        pushTokenRepository.deactivateDuplicateActiveTokens(userId, tenantId, normalized, saved.getId());
        return Map.of("status", "ok", "user_id", userId, "tenant_id", tenantId);
    }

    private static boolean isValidExpoPushToken(String token) {
        return EXPO_PUSH_TOKEN_PREFIXES.stream().anyMatch(token::startsWith);
    }

    public int deactivatePushTokens(String userId, String tenantId) {
        pushTokenRepository.deactivateAllForUser(userId, tenantId);
        return 1;
    }

    public List<NotificationDocument> userNotifications(String userId, boolean unreadOnly) {
        return notificationRepository.findForUser(userId, unreadOnly);
    }

    public NotificationDocument markRead(String notificationId) {
        NotificationDocument doc = notificationRepository.findByUuid(notificationId);
        if (doc == null) {
            throw new ResourceNotFoundException("Notification not found");
        }
        doc.setRead(true);
        doc.setUpdatedAt(Instant.now());
        return notificationRepository.save(doc);
    }

    public NotificationDocument markUnread(String notificationId) {
        NotificationDocument doc = notificationRepository.findByUuid(notificationId);
        if (doc == null) {
            throw new ResourceNotFoundException("Notification not found");
        }
        doc.setRead(false);
        doc.setUpdatedAt(Instant.now());
        return notificationRepository.save(doc);
    }

    @Transactional
    public int markAllAsRead(String userId) {
        return notificationRepository.markAllReadForUser(userId);
    }

    @Transactional
    public int clearUserNotifications(String userId) {
        return notificationRepository.deleteAllForUser(userId);
    }

    private static String titleFor(String event, Map<String, Object> data) {
        if (data != null && data.get("title") != null) {
            return String.valueOf(data.get("title"));
        }
        if ("push_test".equals(event)) {
            return "WFM test alert";
        }
        if ("task_assigned".equals(event)) {
            return "Task assigned";
        }
        if ("task_unassigned".equals(event)) {
            return "Task unassigned";
        }
        if ("task_reject_escalation".equals(event)) {
            return "Task needs dispatcher";
        }
        if ("manual_audit_decision".equals(event)) {
            return "Evidence audit update";
        }
        return event.replace('_', ' ');
    }

    private static String messageFor(String event, Map<String, Object> data) {
        if (data != null && data.get("message") != null) {
            return String.valueOf(data.get("message"));
        }
        if ("task_assigned".equals(event) && data != null) {
            Object title = data.get("task_title");
            if (title != null) {
                return "You have a new task: " + title;
            }
        }
        if ("task_unassigned".equals(event) && data != null) {
            Object title = data.get("task_title");
            if (title != null) {
                return "Task unassigned: " + title;
            }
        }
        if ("push_test".equals(event)) {
            return "Generic push test (no task assignment required).";
        }
        return "Notification for " + event;
    }
}
