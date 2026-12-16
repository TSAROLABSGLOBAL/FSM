package com.wfm.integrated.notification.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.wfm.integrated.notification.config.NotificationProperties;
import com.wfm.integrated.notification.domain.NotificationDocument;
import com.wfm.integrated.notification.domain.PushTokenDocument;
import com.wfm.integrated.notification.repository.NotificationRepository;
import com.wfm.integrated.notification.repository.PushTokenRepository;
import com.wfm.integrated.vendor.repository.TechnicianRepository;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class NotificationServiceTest {

    @Mock
    private NotificationRepository notificationRepository;

    @Mock
    private PushTokenRepository pushTokenRepository;

    @Mock
    private TechnicianRepository technicianRepository;

    @Mock
    private ExpoPushSender expoPushSender;

    private NotificationService notificationService;

    @BeforeEach
    void setUp() {
        notificationService =
                new NotificationService(
                        notificationRepository,
                        pushTokenRepository,
                        technicianRepository,
                        new NotificationProperties("secret-key", true, null),
                        expoPushSender);
    }

    @Test
    void send_inApp_persistsNotificationWithNotificationId() {
        when(notificationRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        Map<String, Object> result =
                notificationService.send(
                        "task_assigned",
                        List.of("tech-1"),
                        Map.of("task_id", "t1"),
                        List.of("in_app"),
                        "default");

        assertThat(result.get("status")).isEqualTo("sent");
        assertThat(result.get("notification_id")).isNotNull();
        ArgumentCaptor<NotificationDocument> captor = ArgumentCaptor.forClass(NotificationDocument.class);
        verify(notificationRepository).save(captor.capture());
        assertThat(captor.getValue().getRecipientId()).isEqualTo("tech-1");
        assertThat(captor.getValue().getData()).containsKey("notification_id");
        assertThat(captor.getValue().getId()).matches("[a-fA-F0-9]{24}");
        assertThat(captor.getValue().getNotificationUuid()).isNotNull();
        assertThat(captor.getValue().getId()).isNotEqualTo(captor.getValue().getNotificationUuid());
    }

    @Test
    void registerPushToken_acceptsExponentAndExpoPrefixes() {
        when(pushTokenRepository.findActiveToken(eq("u1"), eq("default"), any())).thenReturn(Optional.empty());
        when(pushTokenRepository.save(any())).thenAnswer(inv -> {
            PushTokenDocument doc = inv.getArgument(0);
            doc.setId("saved-token-id");
            return doc;
        });

        Map<String, Object> rejected =
                notificationService.registerPushToken("u1", "default", "bad-token", "android");
        assertThat(rejected.get("status")).isEqualTo("rejected");

        Map<String, Object> exponent =
                notificationService.registerPushToken(
                        "u1", "default", "ExponentPushToken[abc]", "android");
        assertThat(exponent.get("status")).isEqualTo("ok");

        Map<String, Object> expo =
                notificationService.registerPushToken("u1", "default", "ExpoPushToken[xyz]", "ios");
        assertThat(expo.get("status")).isEqualTo("ok");
        verify(pushTokenRepository).deactivateOtherTokens("u1", "default", "ExpoPushToken[xyz]");
    }

    @Test
    void send_push_delegatesToExpoPushSenderWhenNotMockedAtSenderLevel() {
        when(pushTokenRepository.findActiveForUsers(anyList(), eq("default")))
                .thenReturn(List.of(new PushTokenDocument()));
        when(expoPushSender.send(any(), any(), any(), any(), anyList()))
                .thenReturn(Map.of("status", "mocked", "tokens", 1));

        Map<String, Object> result =
                notificationService.send(
                        "task_assigned",
                        List.of("tech-1"),
                        Map.of("task_id", "t1"),
                        List.of("push"),
                        "default");

        assertThat(result.get("status")).isEqualTo("sent");
        verify(expoPushSender).send(any(), any(), any(), any(), anyList());
    }

    @Test
    void markUnreadAndMarkAllAndClear() {
        NotificationDocument doc = new NotificationDocument();
        doc.setId("n1");
        when(notificationRepository.findByUuid("n1")).thenReturn(doc);
        when(notificationRepository.save(doc)).thenReturn(doc);
        when(notificationRepository.markAllReadForUser("u1")).thenReturn(2);
        when(notificationRepository.deleteAllForUser("u1")).thenReturn(3);

        notificationService.markUnread("n1");
        assertThat(doc.isRead()).isFalse();

        assertThat(notificationService.markAllAsRead("u1")).isEqualTo(2);
        assertThat(notificationService.clearUserNotifications("u1")).isEqualTo(3);
    }

    @Test
    void internalKeyValidation() {
        assertThat(notificationService.isInternalKeyValid("secret-key")).isTrue();
        assertThat(notificationService.isInternalKeyValid("wrong")).isFalse();
    }
}
