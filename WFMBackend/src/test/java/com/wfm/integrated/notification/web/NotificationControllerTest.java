package com.wfm.integrated.notification.web;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.wfm.integrated.common.web.GlobalExceptionHandler;
import com.wfm.integrated.notification.domain.NotificationDocument;
import com.wfm.integrated.notification.service.NotificationService;
import com.wfm.integrated.security.JwtService;
import com.wfm.integrated.security.JwtProperties;
import com.wfm.integrated.testsupport.WebMvcTestSupport;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = NotificationController.class)
@AutoConfigureMockMvc(addFilters = false)
@Import({GlobalExceptionHandler.class, JwtService.class, WebMvcTestSupport.class})
@EnableConfigurationProperties(JwtProperties.class)
@TestPropertySource(
        properties = {
            "wfm.jwt.secret-key=test-secret-key-min-32-chars-long!!",
            "wfm.jwt.algorithm=HS256",
            "wfm.jwt.access-token-expire-minutes=60"
        })
class NotificationControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @MockBean
    private NotificationService notificationService;

    private String bearerToken;

    @BeforeEach
    void bearerToken() {
        bearerToken =
                "Bearer "
                        + jwtService.createAccessToken(
                                Map.of(
                                        "user_id", "u1",
                                        "username", "tester",
                                        "email", "t@wfm.com",
                                        "tenant_id", "default",
                                        "roles", List.of("admin")));
    }

    @Test
    void health_returnsOk() throws Exception {
        mockMvc.perform(get("/api/v1/notifications/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("healthy"));
    }

    @Test
    void send_withInternalKey() throws Exception {
        when(notificationService.isInternalKeyValid("secret")).thenReturn(true);
        when(notificationService.send(any(), any(), any(), any(), eq("default")))
                .thenReturn(Map.of("notification_id", "n1", "status", "sent"));

        mockMvc.perform(
                        post("/api/v1/notifications/send")
                                .header("X-Internal-Notifications-Key", "secret")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        """
                                        {"event":"task_assigned","recipients":["u1"],"data":{"task_id":"t1"},"channels":["in_app"]}
                                        """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.notification_id").value("n1"));
    }

    @Test
    void getUserNotifications() throws Exception {
        NotificationDocument doc = new NotificationDocument();
        doc.setId("n1");
        doc.setEvent("task_assigned");
        when(notificationService.userNotifications("u1", false)).thenReturn(List.of(doc));

        mockMvc.perform(get("/api/v1/notifications/user/u1").header("Authorization", bearerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.count").value(1));
    }

    @Test
    void markRead_returns200() throws Exception {
        NotificationDocument doc = new NotificationDocument();
        doc.setId("n1");
        when(notificationService.markRead("n1")).thenReturn(doc);

        mockMvc.perform(post("/api/v1/notifications/mark-read/n1").header("Authorization", bearerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.notification_id").value("n1"));
    }

    @Test
    void unregisterPush_returns200() throws Exception {
        mockMvc.perform(post("/api/v1/notifications/push/unregister").header("Authorization", bearerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ok"));
    }

    @Test
    void markUnread_markAllRead_clear() throws Exception {
        NotificationDocument doc = new NotificationDocument();
        doc.setId("n1");
        when(notificationService.markUnread("n1")).thenReturn(doc);
        when(notificationService.markAllAsRead("u1")).thenReturn(2);
        when(notificationService.clearUserNotifications("u1")).thenReturn(1);

        mockMvc.perform(
                        post("/api/v1/notifications/mark-unread/n1").header("Authorization", bearerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.notification_id").value("n1"));

        mockMvc.perform(
                        post("/api/v1/notifications/user/u1/mark-all-read")
                                .header("Authorization", bearerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.modified").value(2));

        mockMvc.perform(
                        delete("/api/v1/notifications/user/u1").header("Authorization", bearerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deleted").value(1));
    }
}
