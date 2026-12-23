package com.ninepaws.backend.dtos.notification;

import com.ninepaws.backend.dtos.transaction.TransactionCategorySummary;
import com.ninepaws.backend.dtos.transaction.TransactionWalletSummary;
import com.ninepaws.backend.entities.Notification;
import com.ninepaws.backend.entities.RecurringTransaction;
import com.ninepaws.backend.enums.NotificationActionStatus;
import com.ninepaws.backend.enums.NotificationType;
import com.ninepaws.backend.enums.TransactionType;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record NotificationResponse(
    UUID id,
    NotificationType type,
    String title,
    String content,
    NotificationActionStatus actionStatus,
    boolean isRead,
    UUID recurringTemplateId,
    UUID budgetId,
    UUID createdTransactionId,
    UUID splitBillId,
    UUID participantId,
    TransactionType recurringType,
    BigDecimal estimatedAmount,
    TransactionWalletSummary wallet,
    TransactionCategorySummary category,
    Instant createdAt) {

  public static NotificationResponse from(Notification notification) {
    RecurringTransaction template = notification.getRecurringTransaction();
    UUID templateId = template != null ? template.getId() : null;
    TransactionType recurringType = template != null ? template.getType() : null;
    BigDecimal estimatedAmount = template != null ? template.getEstimatedAmount() : null;
    TransactionWalletSummary walletSummary =
        template != null && template.getWallet() != null
            ? TransactionWalletSummary.from(template.getWallet())
            : null;
    TransactionCategorySummary categorySummary =
        template != null && template.getCategory() != null
            ? TransactionCategorySummary.from(template.getCategory())
            : null;

    return new NotificationResponse(
        notification.getId(),
        notification.getType(),
        notification.getTitle(),
        notification.getContent(),
        notification.getActionStatus(),
        notification.isRead(),
        templateId,
        notification.getBudget() != null ? notification.getBudget().getId() : null,
        notification.getCreatedTransaction() != null
            ? notification.getCreatedTransaction().getId()
            : null,
        notification.getSplitBill() != null ? notification.getSplitBill().getId() : null,
        notification.getBillParticipant() != null
            ? notification.getBillParticipant().getId()
            : null,
        recurringType,
        estimatedAmount,
        walletSummary,
        categorySummary,
        notification.getCreatedAt());
  }
}
