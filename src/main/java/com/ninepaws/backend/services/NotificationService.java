package com.ninepaws.backend.services;

import com.ninepaws.backend.dtos.notification.ConfirmRecurringNotificationRequest;
import com.ninepaws.backend.dtos.notification.NotificationResponse;
import com.ninepaws.backend.dtos.notification.UnreadCountResponse;
import com.ninepaws.backend.enums.NotificationType;
import java.util.UUID;
import org.springframework.data.domain.Page;

public interface NotificationService {

  Page<NotificationResponse> getNotifications(
      UUID userId, NotificationType type, Boolean unreadOnly, int page, int size);

  UnreadCountResponse getUnreadCount(UUID userId);

  NotificationResponse markAsRead(UUID userId, UUID notificationId);

  void markAllAsRead(UUID userId);

  NotificationResponse confirmRecurringNotification(
      UUID userId, UUID notificationId, ConfirmRecurringNotificationRequest request);

  NotificationResponse skipRecurringNotification(UUID userId, UUID notificationId);
}
