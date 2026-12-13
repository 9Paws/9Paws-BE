package com.ninepaws.backend.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.ninepaws.backend.dtos.notification.ConfirmRecurringNotificationRequest;
import com.ninepaws.backend.dtos.notification.NotificationResponse;
import com.ninepaws.backend.entities.Category;
import com.ninepaws.backend.entities.Notification;
import com.ninepaws.backend.entities.RecurringTransaction;
import com.ninepaws.backend.entities.Transaction;
import com.ninepaws.backend.entities.User;
import com.ninepaws.backend.entities.Wallet;
import com.ninepaws.backend.enums.NotificationActionStatus;
import com.ninepaws.backend.enums.NotificationType;
import com.ninepaws.backend.enums.RecurringFrequency;
import com.ninepaws.backend.enums.TransactionSource;
import com.ninepaws.backend.enums.TransactionType;
import com.ninepaws.backend.enums.WalletType;
import com.ninepaws.backend.exceptions.BaseAppException;
import com.ninepaws.backend.exceptions.error.NotificationErrorCode;
import com.ninepaws.backend.repositories.NotificationRepository;
import com.ninepaws.backend.services.impl.NotificationServiceImpl;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

@ExtendWith(MockitoExtension.class)
class NotificationServiceTest {

  @Mock private NotificationRepository notificationRepository;
  @Mock private TransactionLedgerService transactionLedgerService;

  @InjectMocks private NotificationServiceImpl notificationService;

  private UUID userId;
  private User user;
  private Wallet activeWallet;
  private Wallet archivedWallet;
  private Category billCategory;
  private RecurringTransaction template;

  @BeforeEach
  void setUp() {
    userId = UUID.randomUUID();
    user = User.builder().id(userId).fullName("Mai").email("mai@test.com").build();
    activeWallet =
        Wallet.builder()
            .id(UUID.randomUUID())
            .user(user)
            .name("VCB")
            .type(WalletType.BANK)
            .balance(new BigDecimal("1000000.00"))
            .isArchived(false)
            .build();
    archivedWallet =
        Wallet.builder()
            .id(UUID.randomUUID())
            .user(user)
            .name("Ví cũ")
            .type(WalletType.CASH)
            .balance(BigDecimal.ZERO)
            .isArchived(true)
            .build();
    billCategory =
        Category.builder()
            .id(UUID.randomUUID())
            .name("Hóa đơn")
            .type(TransactionType.EXPENSE)
            .build();
    template =
        RecurringTransaction.builder()
            .id(UUID.randomUUID())
            .wallet(activeWallet)
            .category(billCategory)
            .title("Tiền điện")
            .type(TransactionType.EXPENSE)
            .estimatedAmount(new BigDecimal("500000.00"))
            .frequency(RecurringFrequency.MONTHLY)
            .dayOfPeriod(5)
            .startDate(LocalDate.of(2026, 10, 1))
            .nextOccurrenceDate(LocalDate.of(2026, 10, 5))
            .isActive(true)
            .build();
  }

  @Test
  @DisplayName(
      "confirmRecurringNotification uses custom actualAmount/note or falls back to template defaults")
  void shouldConfirmRecurringNotificationWithActualAmountOverride() {
    UUID notiId = UUID.randomUUID();
    Notification notification =
        Notification.builder()
            .id(notiId)
            .user(user)
            .recurringTransaction(template)
            .type(NotificationType.RECURRING_DUE)
            .title("Đến hạn: Tiền điện")
            .content("Dự kiến 500.000 đ")
            .actionStatus(NotificationActionStatus.PENDING)
            .isRead(false)
            .build();

    Instant customDate = Instant.parse("2026-10-05T12:00:00Z");
    Transaction createdTx =
        Transaction.builder()
            .id(UUID.randomUUID())
            .wallet(activeWallet)
            .category(billCategory)
            .type(TransactionType.EXPENSE)
            .amount(new BigDecimal("620000.00"))
            .note("Tiền điện tháng 10 thực tế")
            .transactionDate(customDate)
            .source(TransactionSource.RECURRING)
            .build();

    when(notificationRepository.findByIdAndUserIdForUpdate(notiId, userId))
        .thenReturn(Optional.of(notification));
    when(transactionLedgerService.recordTransaction(
            userId,
            activeWallet.getId(),
            billCategory.getId(),
            TransactionType.EXPENSE,
            new BigDecimal("620000.00"),
            "Tiền điện tháng 10 thực tế",
            customDate,
            TransactionSource.RECURRING))
        .thenReturn(createdTx);
    when(notificationRepository.saveAndFlush(notification)).thenReturn(notification);

    NotificationResponse res =
        notificationService.confirmRecurringNotification(
            userId,
            notiId,
            new ConfirmRecurringNotificationRequest(
                new BigDecimal("620000.00"), "  Tiền điện tháng 10 thực tế ", customDate));

    assertThat(res.actionStatus()).isEqualTo(NotificationActionStatus.CONFIRMED);
    assertThat(res.isRead()).isTrue();
    assertThat(res.createdTransactionId()).isEqualTo(createdTx.getId());
  }

  @Test
  @DisplayName(
      "confirmRecurringNotification uses estimatedAmount & template title when request null")
  void shouldConfirmWithEstimatedAmountWhenBodyEmpty() {
    UUID notiId = UUID.randomUUID();
    Notification notification =
        Notification.builder()
            .id(notiId)
            .user(user)
            .recurringTransaction(template)
            .type(NotificationType.RECURRING_DUE)
            .title("Đến hạn: Tiền điện")
            .content("Dự kiến 500.000 đ")
            .actionStatus(NotificationActionStatus.PENDING)
            .isRead(false)
            .build();

    Transaction createdTx =
        Transaction.builder()
            .id(UUID.randomUUID())
            .wallet(activeWallet)
            .category(billCategory)
            .type(TransactionType.EXPENSE)
            .amount(new BigDecimal("500000.00"))
            .note("Tiền điện")
            .transactionDate(Instant.now())
            .source(TransactionSource.RECURRING)
            .build();

    when(notificationRepository.findByIdAndUserIdForUpdate(notiId, userId))
        .thenReturn(Optional.of(notification));
    when(transactionLedgerService.recordTransaction(
            eq(userId),
            eq(activeWallet.getId()),
            eq(billCategory.getId()),
            eq(TransactionType.EXPENSE),
            eq(new BigDecimal("500000.00")),
            eq("Tiền điện"),
            any(Instant.class),
            eq(TransactionSource.RECURRING)))
        .thenReturn(createdTx);
    when(notificationRepository.saveAndFlush(notification)).thenReturn(notification);

    NotificationResponse res =
        notificationService.confirmRecurringNotification(userId, notiId, null);

    assertThat(res.actionStatus()).isEqualTo(NotificationActionStatus.CONFIRMED);
    assertThat(res.createdTransactionId()).isEqualTo(createdTx.getId());
  }

  @Test
  @DisplayName(
      "Enforces idempotency (NOTI_653), actionable type (NOTI_652), deleted template (NOTI_654), archived wallet (NOTI_655) and still allows skip")
  void shouldGuardIdempotencyAndTemplateWalletStatesAndAllowSkip() {
    UUID notiId = UUID.randomUUID();

    Notification alreadyConfirmed =
        Notification.builder()
            .id(notiId)
            .user(user)
            .recurringTransaction(template)
            .type(NotificationType.RECURRING_DUE)
            .title("T")
            .content("C")
            .actionStatus(NotificationActionStatus.CONFIRMED)
            .build();
    when(notificationRepository.findByIdAndUserIdForUpdate(notiId, userId))
        .thenReturn(Optional.of(alreadyConfirmed));
    assertThatThrownBy(() -> notificationService.confirmRecurringNotification(userId, notiId, null))
        .isInstanceOf(BaseAppException.class)
        .extracting("errorCode")
        .isEqualTo(NotificationErrorCode.NOTIFICATION_ALREADY_PROCESSED);
    assertThatThrownBy(() -> notificationService.skipRecurringNotification(userId, notiId))
        .isInstanceOf(BaseAppException.class)
        .extracting("errorCode")
        .isEqualTo(NotificationErrorCode.NOTIFICATION_ALREADY_PROCESSED);

    Notification corruptedLinkedTx =
        Notification.builder()
            .id(notiId)
            .user(user)
            .recurringTransaction(template)
            .createdTransaction(Transaction.builder().id(UUID.randomUUID()).build())
            .type(NotificationType.RECURRING_DUE)
            .title("T")
            .content("C")
            .actionStatus(NotificationActionStatus.PENDING)
            .build();
    when(notificationRepository.findByIdAndUserIdForUpdate(notiId, userId))
        .thenReturn(Optional.of(corruptedLinkedTx));
    assertThatThrownBy(() -> notificationService.confirmRecurringNotification(userId, notiId, null))
        .isInstanceOf(BaseAppException.class)
        .extracting("errorCode")
        .isEqualTo(NotificationErrorCode.NOTIFICATION_ALREADY_PROCESSED);

    Notification budgetAlert =
        Notification.builder()
            .id(notiId)
            .user(user)
            .type(NotificationType.BUDGET_ALERT)
            .title("[Vượt ngân sách]")
            .content("C")
            .build();
    when(notificationRepository.findByIdAndUserIdForUpdate(notiId, userId))
        .thenReturn(Optional.of(budgetAlert));
    assertThatThrownBy(() -> notificationService.confirmRecurringNotification(userId, notiId, null))
        .isInstanceOf(BaseAppException.class)
        .extracting("errorCode")
        .isEqualTo(NotificationErrorCode.NOTIFICATION_NOT_ACTIONABLE);

    Notification deletedTemplateNoti =
        Notification.builder()
            .id(notiId)
            .user(user)
            .recurringTransaction(null)
            .type(NotificationType.RECURRING_DUE)
            .title("T")
            .content("C")
            .actionStatus(NotificationActionStatus.PENDING)
            .build();
    when(notificationRepository.findByIdAndUserIdForUpdate(notiId, userId))
        .thenReturn(Optional.of(deletedTemplateNoti));
    assertThatThrownBy(() -> notificationService.confirmRecurringNotification(userId, notiId, null))
        .isInstanceOf(BaseAppException.class)
        .extracting("errorCode")
        .isEqualTo(NotificationErrorCode.RECURRING_TEMPLATE_DELETED);

    // Skip MUST succeed even when template was deleted!
    when(notificationRepository.saveAndFlush(deletedTemplateNoti)).thenReturn(deletedTemplateNoti);
    NotificationResponse skippedDeleted =
        notificationService.skipRecurringNotification(userId, notiId);
    assertThat(skippedDeleted.actionStatus()).isEqualTo(NotificationActionStatus.SKIPPED);
    assertThat(skippedDeleted.isRead()).isTrue();

    RecurringTransaction archivedTemplate =
        RecurringTransaction.builder()
            .id(UUID.randomUUID())
            .wallet(archivedWallet)
            .category(billCategory)
            .title("T")
            .type(TransactionType.EXPENSE)
            .estimatedAmount(new BigDecimal("100000.00"))
            .frequency(RecurringFrequency.MONTHLY)
            .startDate(LocalDate.of(2026, 10, 1))
            .nextOccurrenceDate(LocalDate.of(2026, 10, 5))
            .isActive(false)
            .build();
    Notification archivedWalletNoti =
        Notification.builder()
            .id(notiId)
            .user(user)
            .recurringTransaction(archivedTemplate)
            .type(NotificationType.RECURRING_DUE)
            .title("T")
            .content("C")
            .actionStatus(NotificationActionStatus.PENDING)
            .build();
    when(notificationRepository.findByIdAndUserIdForUpdate(notiId, userId))
        .thenReturn(Optional.of(archivedWalletNoti));
    assertThatThrownBy(() -> notificationService.confirmRecurringNotification(userId, notiId, null))
        .isInstanceOf(BaseAppException.class)
        .extracting("errorCode")
        .isEqualTo(NotificationErrorCode.RECURRING_WALLET_ARCHIVED);

    verifyNoInteractions(transactionLedgerService);
  }

  @Test
  @DisplayName(
      "Lists paginated notifications with clamped page/size, returns unread count, and marks read")
  void shouldListCountAndMarkRead() {
    when(notificationRepository.findFilteredByUserId(userId, null, true, PageRequest.of(0, 100)))
        .thenReturn(new PageImpl<>(List.of()));

    Page<NotificationResponse> page =
        notificationService.getNotifications(userId, null, true, -2, 500);
    assertThat(page.getContent()).isEmpty();

    when(notificationRepository.countByUserIdAndIsReadFalse(userId)).thenReturn(3L);
    assertThat(notificationService.getUnreadCount(userId).unreadCount()).isEqualTo(3L);

    notificationService.markAllAsRead(userId);
    verify(notificationRepository).markAllAsReadByUserId(userId);
  }
}
