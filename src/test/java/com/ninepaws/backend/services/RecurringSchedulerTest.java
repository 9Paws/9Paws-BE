package com.ninepaws.backend.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ninepaws.backend.entities.Category;
import com.ninepaws.backend.entities.Notification;
import com.ninepaws.backend.entities.RecurringTransaction;
import com.ninepaws.backend.entities.User;
import com.ninepaws.backend.entities.Wallet;
import com.ninepaws.backend.enums.NotificationActionStatus;
import com.ninepaws.backend.enums.NotificationType;
import com.ninepaws.backend.enums.RecurringFrequency;
import com.ninepaws.backend.enums.TransactionType;
import com.ninepaws.backend.enums.WalletType;
import com.ninepaws.backend.repositories.NotificationRepository;
import com.ninepaws.backend.repositories.RecurringTransactionRepository;
import com.ninepaws.backend.repositories.UserRepository;
import com.ninepaws.backend.services.impl.DailyReminderScheduler;
import com.ninepaws.backend.services.impl.RecurringDueProcessor;
import com.ninepaws.backend.services.impl.RecurringScheduleCalculator;
import com.ninepaws.backend.services.impl.RecurringTransactionScheduler;
import com.ninepaws.backend.utils.PeriodUtils;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class RecurringSchedulerTest {

  @Mock private RecurringTransactionRepository recurringTransactionRepository;
  @Mock private NotificationRepository notificationRepository;
  @Mock private UserRepository userRepository;
  @Mock private RecurringDueProcessor mockDueProcessor;

  private RecurringScheduleCalculator scheduleCalculator;
  private RecurringDueProcessor dueProcessor;

  private User user;
  private Wallet activeWallet;
  private Wallet archivedWallet;
  private Category billCategory;

  @BeforeEach
  void setUp() {
    scheduleCalculator = new RecurringScheduleCalculator();
    dueProcessor =
        new RecurringDueProcessor(
            recurringTransactionRepository, notificationRepository, scheduleCalculator);

    user = User.builder().id(UUID.randomUUID()).fullName("Mai").email("mai@test.com").build();
    activeWallet =
        Wallet.builder()
            .id(UUID.randomUUID())
            .user(user)
            .name("VCB")
            .type(WalletType.BANK)
            .balance(new BigDecimal("5000000.00"))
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
  }

  @Test
  @DisplayName(
      "Due MONTHLY day 31 creates single PENDING RECURRING_DUE and clamps to Feb 28 then restores Mar 31")
  void shouldProcessDueMonthlyDay31Rollover() {
    UUID recurringId = UUID.randomUUID();
    RecurringTransaction template =
        RecurringTransaction.builder()
            .id(recurringId)
            .wallet(activeWallet)
            .category(billCategory)
            .title("Tiền nhà")
            .type(TransactionType.EXPENSE)
            .estimatedAmount(new BigDecimal("4500000.00"))
            .frequency(RecurringFrequency.MONTHLY)
            .dayOfPeriod(31)
            .startDate(LocalDate.of(2026, 1, 31))
            .nextOccurrenceDate(LocalDate.of(2026, 1, 31))
            .isActive(true)
            .build();

    when(recurringTransactionRepository.findByIdForUpdate(recurringId))
        .thenReturn(Optional.of(template));

    dueProcessor.processDueTemplate(recurringId, LocalDate.of(2026, 1, 31));

    ArgumentCaptor<Notification> notiCaptor = ArgumentCaptor.forClass(Notification.class);
    verify(notificationRepository).save(notiCaptor.capture());
    Notification created = notiCaptor.getValue();
    assertThat(created.getType()).isEqualTo(NotificationType.RECURRING_DUE);
    assertThat(created.getActionStatus()).isEqualTo(NotificationActionStatus.PENDING);
    assertThat(created.isRead()).isFalse();
    assertThat(created.getCreatedTransaction()).isNull();
    assertThat(created.getTitle()).contains("Tiền nhà");
    assertThat(template.getNextOccurrenceDate()).isEqualTo(LocalDate.of(2026, 2, 28));
    assertThat(template.isActive()).isTrue();

    // Simulate February 28 trigger -> advances back to March 31
    dueProcessor.processDueTemplate(recurringId, LocalDate.of(2026, 2, 28));
    assertThat(template.getNextOccurrenceDate()).isEqualTo(LocalDate.of(2026, 3, 31));
  }

  @Test
  @DisplayName(
      "Overdue DAILY template after 3-day downtime emits ONLY 1 notification and jumps strictly past today")
  void shouldEmitSingleNotificationForOverdueTemplateAndDeactivatePastEndDate() {
    UUID recurringId = UUID.randomUUID();
    RecurringTransaction overdueDaily =
        RecurringTransaction.builder()
            .id(recurringId)
            .wallet(activeWallet)
            .category(billCategory)
            .title("Cà phê sáng")
            .type(TransactionType.EXPENSE)
            .estimatedAmount(new BigDecimal("35000.00"))
            .frequency(RecurringFrequency.DAILY)
            .startDate(LocalDate.of(2026, 10, 1))
            .nextOccurrenceDate(LocalDate.of(2026, 10, 5))
            .endDate(LocalDate.of(2026, 10, 8))
            .isActive(true)
            .build();

    when(recurringTransactionRepository.findByIdForUpdate(recurringId))
        .thenReturn(Optional.of(overdueDaily));

    dueProcessor.processDueTemplate(recurringId, LocalDate.of(2026, 10, 8));

    verify(notificationRepository, times(1)).save(any(Notification.class));
    assertThat(overdueDaily.getNextOccurrenceDate()).isEqualTo(LocalDate.of(2026, 10, 9));
    assertThat(overdueDaily.isActive()).isFalse();
  }

  @Test
  @DisplayName("Archived wallet deactivates recurring template without creating notification")
  void shouldDeactivateTemplateWhenWalletArchived() {
    UUID recurringId = UUID.randomUUID();
    RecurringTransaction template =
        RecurringTransaction.builder()
            .id(recurringId)
            .wallet(archivedWallet)
            .category(billCategory)
            .title("Internet")
            .type(TransactionType.EXPENSE)
            .estimatedAmount(new BigDecimal("200000.00"))
            .frequency(RecurringFrequency.MONTHLY)
            .dayOfPeriod(10)
            .startDate(LocalDate.of(2026, 10, 10))
            .nextOccurrenceDate(LocalDate.of(2026, 10, 10))
            .isActive(true)
            .build();

    when(recurringTransactionRepository.findByIdForUpdate(recurringId))
        .thenReturn(Optional.of(template));

    dueProcessor.processDueTemplate(recurringId, LocalDate.of(2026, 10, 10));

    verify(notificationRepository, never()).save(any());
    assertThat(template.isActive()).isFalse();
    verify(recurringTransactionRepository).save(template);
  }

  @Test
  @DisplayName("RecurringTransactionScheduler isolates item failures and continues remaining items")
  void shouldIsolateFailuresInBatch() {
    UUID failingId = UUID.randomUUID();
    UUID succeedingId = UUID.randomUUID();
    Clock fixedClock =
        Clock.fixed(Instant.parse("2026-10-10T00:00:00Z"), PeriodUtils.BUSINESS_ZONE);
    RecurringTransactionScheduler scheduler =
        new RecurringTransactionScheduler(
            recurringTransactionRepository, mockDueProcessor, fixedClock);

    LocalDate expectedToday = LocalDate.of(2026, 10, 10);
    when(recurringTransactionRepository.findDueActiveIds(expectedToday))
        .thenReturn(List.of(failingId, succeedingId));
    doThrow(new RuntimeException("Simulated DB timeout"))
        .when(mockDueProcessor)
        .processDueTemplate(failingId, expectedToday);

    scheduler.processDueRecurringTransactions();

    verify(mockDueProcessor).processDueTemplate(failingId, expectedToday);
    verify(mockDueProcessor).processDueTemplate(succeedingId, expectedToday);
  }

  @Test
  @DisplayName(
      "DailyReminderScheduler computes Asia/Ho_Chi_Minh bounds and creates DAILY_REMINDER with null actionStatus")
  void shouldSendDailyRemindersForVietnamTimezone() {
    // 2026-10-10 20:05 Asia/Ho_Chi_Minh == 2026-10-10 13:05 UTC
    ZonedDateTime vnNow = ZonedDateTime.of(2026, 10, 10, 20, 5, 0, 0, PeriodUtils.BUSINESS_ZONE);
    Clock fixedClock = Clock.fixed(vnNow.toInstant(), PeriodUtils.BUSINESS_ZONE);
    DailyReminderScheduler scheduler =
        new DailyReminderScheduler(userRepository, notificationRepository, fixedClock);

    Instant expectedStart =
        LocalDate.of(2026, 10, 10).atStartOfDay(PeriodUtils.BUSINESS_ZONE).toInstant();
    Instant expectedEnd =
        LocalDate.of(2026, 10, 11).atStartOfDay(PeriodUtils.BUSINESS_ZONE).toInstant();

    when(userRepository.findUsersNeedingDailyReminder(
            LocalTime.of(20, 5), expectedStart, expectedEnd))
        .thenReturn(List.of(user));

    scheduler.sendDailyReminders();

    ArgumentCaptor<Notification> notiCaptor = ArgumentCaptor.forClass(Notification.class);
    verify(notificationRepository).save(notiCaptor.capture());
    Notification reminder = notiCaptor.getValue();
    assertThat(reminder.getUser()).isEqualTo(user);
    assertThat(reminder.getType()).isEqualTo(NotificationType.DAILY_REMINDER);
    assertThat(reminder.getActionStatus()).isNull();
    assertThat(reminder.isRead()).isFalse();
  }
}
