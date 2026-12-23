package com.ninepaws.backend.controllers;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ninepaws.backend.dtos.notification.NotificationResponse;
import com.ninepaws.backend.dtos.notification.UnreadCountResponse;
import com.ninepaws.backend.enums.NotificationActionStatus;
import com.ninepaws.backend.enums.NotificationType;
import com.ninepaws.backend.exceptions.BaseAppException;
import com.ninepaws.backend.exceptions.GlobalExceptionHandler;
import com.ninepaws.backend.exceptions.error.NotificationErrorCode;
import com.ninepaws.backend.security.UserPrincipal;
import com.ninepaws.backend.services.NotificationService;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

@ExtendWith(MockitoExtension.class)
class NotificationControllerTest {

  @Mock private NotificationService notificationService;
  @InjectMocks private NotificationController controller;

  private MockMvc mockMvc;
  private UUID userId;

  @BeforeEach
  void setUp() {
    mockMvc =
        MockMvcBuilders.standaloneSetup(controller)
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();
    userId = UUID.randomUUID();
    UserPrincipal principal =
        new UserPrincipal(userId, "mai@test.com", "pass", true, Collections.emptyList());
    SecurityContextHolder.getContext()
        .setAuthentication(
            new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities()));
  }

  @AfterEach
  void tearDown() {
    SecurityContextHolder.clearContext();
  }

  @Test
  @DisplayName("GET, unread-count, mark-read, confirm (with/without body) and skip work cleanly")
  void shouldSupportAllNotificationEndpoints() throws Exception {
    UUID id = UUID.randomUUID();
    UUID splitBillId = UUID.randomUUID();
    UUID participantId = UUID.randomUUID();
    NotificationResponse sample =
        new NotificationResponse(
            id,
            NotificationType.RECURRING_DUE,
            "Đến hạn: Tiền điện",
            "Dự kiến 500k",
            NotificationActionStatus.PENDING,
            false,
            UUID.randomUUID(),
            null,
            null,
            null,
            null,
            null,
            new BigDecimal("500000.00"),
            null,
            null,
            Instant.now());
    NotificationResponse splitBillPending =
        new NotificationResponse(
            UUID.randomUUID(),
            NotificationType.SPLIT_BILL_TRANSFER_PENDING,
            "Nam báo đã chuyển khoản",
            "Nam báo đã chuyển 250.000 đ cho hóa đơn Lẩu.",
            NotificationActionStatus.PENDING,
            false,
            null,
            null,
            null,
            splitBillId,
            participantId,
            null,
            null,
            null,
            null,
            Instant.now());

    when(notificationService.getNotifications(userId, NotificationType.RECURRING_DUE, false, 0, 20))
        .thenReturn(new PageImpl<>(List.of(sample), PageRequest.of(0, 20), 1));
    when(notificationService.getNotifications(
            userId, NotificationType.SPLIT_BILL_TRANSFER_PENDING, true, 0, 20))
        .thenReturn(new PageImpl<>(List.of(splitBillPending), PageRequest.of(0, 20), 1));
    when(notificationService.getUnreadCount(userId)).thenReturn(new UnreadCountResponse(4));
    when(notificationService.markAsRead(userId, id)).thenReturn(sample);
    doNothing().when(notificationService).markAllAsRead(userId);
    when(notificationService.confirmRecurringNotification(eq(userId), eq(id), any()))
        .thenReturn(sample);
    when(notificationService.skipRecurringNotification(userId, id)).thenReturn(sample);

    mockMvc
        .perform(
            get("/api/v1/notifications")
                .param("type", "RECURRING_DUE")
                .param("unreadOnly", "false"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.httpStatus").value(200))
        .andExpect(jsonPath("$.data.items[0].title").value("Đến hạn: Tiền điện"));

    mockMvc
        .perform(
            get("/api/v1/notifications")
                .param("type", "SPLIT_BILL_TRANSFER_PENDING")
                .param("unreadOnly", "true"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.httpStatus").value(200))
        .andExpect(jsonPath("$.data.items[0].splitBillId").value(splitBillId.toString()))
        .andExpect(jsonPath("$.data.items[0].participantId").value(participantId.toString()))
        .andExpect(jsonPath("$.data.items[0].type").value("SPLIT_BILL_TRANSFER_PENDING"));

    mockMvc
        .perform(get("/api/v1/notifications/unread-count"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.unreadCount").value(4));

    mockMvc
        .perform(patch("/api/v1/notifications/{id}/read", id))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.httpStatus").value(200));

    mockMvc
        .perform(patch("/api/v1/notifications/read-all"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.httpStatus").value(200));

    // Confirm without body
    mockMvc
        .perform(post("/api/v1/notifications/{id}/confirm", id))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.httpStatus").value(200));

    // Confirm with custom actualAmount JSON body
    mockMvc
        .perform(
            post("/api/v1/notifications/{id}/confirm", id)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"actualAmount\": 620000.00, \"note\": \"Thực tế\"}"))
        .andExpect(status().isOk());

    mockMvc.perform(post("/api/v1/notifications/{id}/skip", id)).andExpect(status().isOk());
  }

  @Test
  @DisplayName("Validates confirm payload and maps 409 NOTI_653 and 400 WEB_400")
  void shouldValidateAndMapErrors() throws Exception {
    UUID id = UUID.randomUUID();
    mockMvc
        .perform(
            post("/api/v1/notifications/{id}/confirm", id)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"actualAmount\": 0}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.httpStatus").value(400));

    when(notificationService.confirmRecurringNotification(eq(userId), eq(id), any()))
        .thenThrow(new BaseAppException(NotificationErrorCode.NOTIFICATION_ALREADY_PROCESSED));
    mockMvc
        .perform(post("/api/v1/notifications/{id}/confirm", id))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.errorCode").value("NOTI_653"));
  }
}
