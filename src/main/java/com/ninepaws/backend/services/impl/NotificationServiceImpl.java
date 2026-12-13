package com.ninepaws.backend.services.impl;

import com.ninepaws.backend.dtos.notification.ConfirmRecurringNotificationRequest;
import com.ninepaws.backend.dtos.notification.NotificationResponse;
import com.ninepaws.backend.dtos.notification.UnreadCountResponse;
import com.ninepaws.backend.entities.Notification;
import com.ninepaws.backend.entities.RecurringTransaction;
import com.ninepaws.backend.entities.Transaction;
import com.ninepaws.backend.enums.NotificationActionStatus;
import com.ninepaws.backend.enums.NotificationType;
import com.ninepaws.backend.enums.TransactionSource;
import com.ninepaws.backend.exceptions.BaseAppException;
import com.ninepaws.backend.exceptions.error.NotificationErrorCode;
import com.ninepaws.backend.repositories.NotificationRepository;
import com.ninepaws.backend.services.NotificationService;
import com.ninepaws.backend.services.TransactionLedgerService;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class NotificationServiceImpl implements NotificationService {

  private static final int MAX_PAGE_SIZE = 100;

  private final NotificationRepository notificationRepository;
  private final TransactionLedgerService transactionLedgerService;

  @Override
  @Transactional(readOnly = true)
  public Page<NotificationResponse> getNotifications(
      UUID userId, NotificationType type, Boolean unreadOnly, int page, int size) {
    int normalizedPage = Math.max(page, 0);
    int normalizedSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
    return notificationRepository
        .findFilteredByUserId(
            userId, type, unreadOnly, PageRequest.of(normalizedPage, normalizedSize))
        .map(NotificationResponse::from);
  }

  @Override
  @Transactional(readOnly = true)
  public UnreadCountResponse getUnreadCount(UUID userId) {
    return new UnreadCountResponse(notificationRepository.countByUserIdAndIsReadFalse(userId));
  }

  @Override
  @Transactional
  public NotificationResponse markAsRead(UUID userId, UUID notificationId) {
    Notification notification =
        notificationRepository
            .findByIdAndUserId(notificationId, userId)
            .orElseThrow(() -> new BaseAppException(NotificationErrorCode.NOTIFICATION_NOT_FOUND));
    if (!notification.isRead()) {
      notification.setRead(true);
      notification = notificationRepository.saveAndFlush(notification);
    }
    return NotificationResponse.from(notification);
  }

  @Override
  @Transactional
  public void markAllAsRead(UUID userId) {
    notificationRepository.markAllAsReadByUserId(userId);
  }

  @Override
  @Transactional
  public NotificationResponse confirmRecurringNotification(
      UUID userId, UUID notificationId, ConfirmRecurringNotificationRequest request) {
    Notification notification = lockPendingRecurringNotification(userId, notificationId);

    RecurringTransaction template = notification.getRecurringTransaction();
    if (template == null) {
      throw new BaseAppException(NotificationErrorCode.RECURRING_TEMPLATE_DELETED);
    }
    if (template.getWallet().isArchived()) {
      throw new BaseAppException(NotificationErrorCode.RECURRING_WALLET_ARCHIVED);
    }

    BigDecimal actualAmount =
        request != null && request.actualAmount() != null
            ? request.actualAmount()
            : template.getEstimatedAmount();
    String note =
        request != null && request.note() != null && !request.note().isBlank()
            ? request.note().trim()
            : template.getTitle();
    Instant transactionDate =
        request != null && request.transactionDate() != null
            ? request.transactionDate()
            : Instant.now();

    Transaction createdTransaction =
        transactionLedgerService.recordTransaction(
            userId,
            template.getWallet().getId(),
            template.getCategory().getId(),
            template.getType(),
            actualAmount,
            note,
            transactionDate,
            TransactionSource.RECURRING);

    notification.setActionStatus(NotificationActionStatus.CONFIRMED);
    notification.setCreatedTransaction(createdTransaction);
    notification.setRead(true);

    Notification saved = notificationRepository.saveAndFlush(notification);
    return NotificationResponse.from(saved);
  }

  @Override
  @Transactional
  public NotificationResponse skipRecurringNotification(UUID userId, UUID notificationId) {
    Notification notification = lockPendingRecurringNotification(userId, notificationId);
    notification.setActionStatus(NotificationActionStatus.SKIPPED);
    notification.setRead(true);

    Notification saved = notificationRepository.saveAndFlush(notification);
    return NotificationResponse.from(saved);
  }

  private Notification lockPendingRecurringNotification(UUID userId, UUID notificationId) {
    Notification notification =
        notificationRepository
            .findByIdAndUserIdForUpdate(notificationId, userId)
            .orElseThrow(() -> new BaseAppException(NotificationErrorCode.NOTIFICATION_NOT_FOUND));

    if (notification.getType() != NotificationType.RECURRING_DUE) {
      throw new BaseAppException(NotificationErrorCode.NOTIFICATION_NOT_ACTIONABLE);
    }
    if (notification.getActionStatus() != NotificationActionStatus.PENDING
        || notification.getCreatedTransaction() != null) {
      throw new BaseAppException(NotificationErrorCode.NOTIFICATION_ALREADY_PROCESSED);
    }
    return notification;
  }
}
