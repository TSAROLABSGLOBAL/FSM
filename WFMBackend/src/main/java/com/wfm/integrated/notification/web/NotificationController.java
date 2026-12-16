package com.wfm.integrated.notification.web;

import com.wfm.integrated.notification.domain.NotificationDocument;
import com.wfm.integrated.notification.service.NotificationService;
import com.wfm.integrated.security.JwtService;
import com.wfm.integrated.security.TokenPrincipal;
import io.jsonwebtoken.JwtException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/notifications")
public class NotificationController {

    private final NotificationService notificationService;
    private final JwtService jwtService;

    public NotificationController(NotificationService notificationService, JwtService jwtService) {
        this.notificationService = notificationService;
        this.jwtService = jwtService;
    }

    public record SendNotificationBody(
            @NotBlank String event,
            @NotEmpty List<String> recipients,
            Map<String, Object> data,
            List<String> channels) {}

    public record PushRegisterBody(@NotBlank String expo_push_token, String platform) {}

    @GetMapping("/health")
    public Map<String, String> health() {
        return Map.of("status", "healthy", "service", "notification-service");
    }

    @PostMapping("/send")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> send(
            @Valid @RequestBody SendNotificationBody body,
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @RequestHeader(value = "X-Internal-Notifications-Key", required = false) String internalKey) {
        String tenantId = resolveTenant(authorization, internalKey);
        Map<String, Object> data = body.data() != null ? new HashMap<>(body.data()) : new HashMap<>();
        data.putIfAbsent("tenant_id", tenantId);
        return notificationService.send(body.event(), body.recipients(), data, body.channels(), tenantId);
    }

    @PostMapping("/push/register")
    public Map<String, Object> registerPush(
            @Valid @RequestBody PushRegisterBody body,
            @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
        TokenPrincipal user = requireUser(authorization);
        return notificationService.registerPushToken(
                user.userId(), user.tenantId(), body.expo_push_token(), body.platform());
    }

    @PostMapping("/push/unregister")
    public Map<String, Object> unregisterPush(@RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
        TokenPrincipal user = requireUser(authorization);
        notificationService.deactivatePushTokens(user.userId(), user.tenantId());
        return Map.of("status", "ok", "deactivated", 1);
    }

    @GetMapping("/user/{userId}")
    public Map<String, Object> userNotifications(
            @PathVariable String userId,
            @RequestParam(defaultValue = "false") boolean unread_only,
            @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
        requireUser(authorization);
        List<NotificationDocument> list = notificationService.userNotifications(userId, unread_only);
        return Map.of("notifications", list, "count", list.size());
    }

    @PostMapping("/mark-read/{notificationId}")
    public Map<String, Object> markRead(
            @PathVariable String notificationId,
            @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
        requireUser(authorization);
        NotificationDocument updated = notificationService.markRead(notificationId);
        return Map.of("status", "success", "notification_id", updated.getId());
    }

    @PostMapping("/mark-unread/{notificationId}")
    public Map<String, Object> markUnread(
            @PathVariable String notificationId,
            @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
        requireUser(authorization);
        NotificationDocument updated = notificationService.markUnread(notificationId);
        return Map.of("status", "success", "notification_id", updated.getId());
    }

    @PostMapping("/user/{userId}/mark-all-read")
    public Map<String, Object> markAllRead(
            @PathVariable String userId,
            @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
        requireUser(authorization);
        int modified = notificationService.markAllAsRead(userId);
        return Map.of("status", "success", "modified", modified);
    }

    @DeleteMapping("/user/{userId}")
    public Map<String, Object> clearUserNotifications(
            @PathVariable String userId,
            @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
        requireUser(authorization);
        int deleted = notificationService.clearUserNotifications(userId);
        return Map.of("status", "success", "deleted", deleted);
    }

    private String resolveTenant(String authorization, String internalKey) {
        if (notificationService.isInternalKeyValid(internalKey)) {
            return "default";
        }
        return requireUser(authorization).tenantId();
    }

    private TokenPrincipal requireUser(String authorization) {
        if (authorization == null || !authorization.startsWith("Bearer ")) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Not authenticated");
        }
        try {
            return jwtService.toPrincipal(jwtService.parseToken(authorization.substring(7)));
        } catch (JwtException ex) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Not authenticated");
        }
    }
}
