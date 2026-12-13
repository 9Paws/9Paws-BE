package com.ninepaws.backend.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.ninepaws.backend.entities.Budget;
import com.ninepaws.backend.entities.Category;
import com.ninepaws.backend.entities.Notification;
import com.ninepaws.backend.entities.User;
import com.ninepaws.backend.enums.NotificationType;
import com.ninepaws.backend.enums.TransactionType;
import com.ninepaws.backend.events.TransactionChangedEvent;
import com.ninepaws.backend.repositories.BudgetRepository;
import com.ninepaws.backend.repositories.NotificationRepository;
import com.ninepaws.backend.repositories.TransactionRepository;
import com.ninepaws.backend.services.impl.BudgetAlertServiceImpl;
import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class BudgetAlertServiceTest {

  @Mock private BudgetRepository budgetRepository;
  @Mock private TransactionRepository transactionRepository;
  @Mock private NotificationRepository notificationRepository;

  @InjectMocks private BudgetAlertServiceImpl budgetAlertService;

  private UUID userId;
  private User user;
  private Category food;

  @BeforeEach
  void setUp() {
    userId = UUID.randomUUID();
    user = User.builder().id(userId).fullName("Mai").email("mai@test.com").build();
    food =
        Category.builder()
            .id(UUID.randomUUID())
            .name("Ẩm thực")
            .type(TransactionType.EXPENSE)
            .build();
  }

  @Test
  @DisplayName(
      "Locks affected budgets in ascending unsigned UUID.toString() order to prevent deadlocks")
  void shouldLockAffectedBudgetsInAscendingLexicographicalUuidOrder() {
    // ffffffff-... is negative in signed UUID.compareTo(), but lexicographically AFTER 00000000-...
    UUID highUuid = UUID.fromString("ffffffff-0000-0000-0000-000000000001");
    UUID lowUuid = UUID.fromString("00000000-0000-0000-0000-000000000002");

    Budget lowBudget =
        Budget.builder()
            .id(lowUuid)
            .user(user)
            .category(food)
            .month(10)
            .year(2026)
            .amountLimit(new BigDecimal("1000000.00"))
            .alertThreshold(80)
            .build();
    Budget highBudget =
        Budget.builder()
            .id(highUuid)
            .user(user)
            .category(null)
            .month(10)
            .year(2026)
            .amountLimit(new BigDecimal("2000000.00"))
            .alertThreshold(80)
            .build();

    when(budgetRepository.findAffectedBudgetIds(userId, 10, 2026, Set.of(food.getId())))
        .thenReturn(List.of(highUuid, lowUuid));
    when(budgetRepository.findByIdForUpdate(lowUuid)).thenReturn(Optional.of(lowBudget));
    when(budgetRepository.findByIdForUpdate(highUuid)).thenReturn(Optional.of(highBudget));
    when(transactionRepository.sumExpenseBetween(eq(userId), any(), any(), any()))
        .thenReturn(new BigDecimal("100000.00"));

    budgetAlertService.evaluateBudgetsForTransactionChange(
        new TransactionChangedEvent(userId, Set.of(food.getId()), Set.of(YearMonth.of(2026, 10))));

    InOrder order = inOrder(budgetRepository);
    order.verify(budgetRepository).findByIdForUpdate(lowUuid);
    order.verify(budgetRepository).findByIdForUpdate(highUuid);
    verifyNoInteractions(notificationRepository);
  }

  @Test
  @DisplayName("Uses findTotalBudgetIds safely when event has empty categoryIds")
  void shouldFallbackToTotalBudgetLookupWhenCategoryIdsEmpty() {
    UUID totalBudgetId = UUID.randomUUID();
    when(budgetRepository.findTotalBudgetIds(userId, 10, 2026)).thenReturn(List.of(totalBudgetId));
    when(budgetRepository.findByIdForUpdate(totalBudgetId)).thenReturn(Optional.empty());

    budgetAlertService.evaluateBudgetsForTransactionChange(
        new TransactionChangedEvent(userId, Set.of(), Set.of(YearMonth.of(2026, 10))));

    verify(budgetRepository).findTotalBudgetIds(userId, 10, 2026);
    verify(budgetRepository, never()).findAffectedBudgetIds(any(), eq(10), eq(2026), any());
  }

  @Test
  @DisplayName("85% usage creates 1 [Cảnh báo ngân sách] notification; 92% does not duplicate")
  void shouldEmitWarningOnceWithinWarningZone() {
    Budget budget =
        Budget.builder()
            .id(UUID.randomUUID())
            .user(user)
            .category(food)
            .month(10)
            .year(2026)
            .amountLimit(new BigDecimal("1000000.00"))
            .alertThreshold(80)
            .build();

    when(transactionRepository.sumExpenseBetween(eq(userId), any(), any(), eq(food.getId())))
        .thenReturn(new BigDecimal("850000.00"));
    when(notificationRepository.existsByBudgetIdAndTypeAndTitleStartingWith(
            budget.getId(),
            NotificationType.BUDGET_ALERT,
            BudgetAlertServiceImpl.WARNING_TITLE_PREFIX))
        .thenReturn(false);

    BigDecimal firstSpent = budgetAlertService.evaluateLockedBudget(budget);
    assertThat(firstSpent).isEqualByComparingTo("850000.00");

    ArgumentCaptor<Notification> captor = ArgumentCaptor.forClass(Notification.class);
    verify(notificationRepository).save(captor.capture());
    Notification saved = captor.getValue();
    assertThat(saved.getType()).isEqualTo(NotificationType.BUDGET_ALERT);
    assertThat(saved.getBudget()).isSameAs(budget);
    assertThat(saved.getActionStatus()).isNull();
    assertThat(saved.isRead()).isFalse();
    assertThat(saved.getTitle()).startsWith(BudgetAlertServiceImpl.WARNING_TITLE_PREFIX);

    // Next transaction pushes to 92%: warning already exists -> no new notification
    when(transactionRepository.sumExpenseBetween(eq(userId), any(), any(), eq(food.getId())))
        .thenReturn(new BigDecimal("920000.00"));
    when(notificationRepository.existsByBudgetIdAndTypeAndTitleStartingWith(
            budget.getId(),
            NotificationType.BUDGET_ALERT,
            BudgetAlertServiceImpl.WARNING_TITLE_PREFIX))
        .thenReturn(true);

    BigDecimal secondSpent = budgetAlertService.evaluateLockedBudget(budget);
    assertThat(secondSpent).isEqualByComparingTo("920000.00");
    verify(notificationRepository).save(any()); // still only 1 save total
  }

  @Test
  @DisplayName(
      "Jumping directly 0% -> 120% emits ONLY [Vượt ngân sách], and 130% does not duplicate")
  void shouldEmitOnlyExceededOnDirectJumpOver100AndDeduplicate() {
    Budget budget =
        Budget.builder()
            .id(UUID.randomUUID())
            .user(user)
            .category(null)
            .month(10)
            .year(2026)
            .amountLimit(new BigDecimal("1000000.00"))
            .alertThreshold(80)
            .build();

    when(transactionRepository.sumExpenseBetween(eq(userId), any(), any(), eq(null)))
        .thenReturn(new BigDecimal("1200000.00"));
    when(notificationRepository.existsByBudgetIdAndTypeAndTitleStartingWith(
            budget.getId(),
            NotificationType.BUDGET_ALERT,
            BudgetAlertServiceImpl.EXCEEDED_TITLE_PREFIX))
        .thenReturn(false);

    budgetAlertService.evaluateLockedBudget(budget);

    ArgumentCaptor<Notification> captor = ArgumentCaptor.forClass(Notification.class);
    verify(notificationRepository).save(captor.capture());
    assertThat(captor.getValue().getTitle())
        .startsWith(BudgetAlertServiceImpl.EXCEEDED_TITLE_PREFIX);
    verify(notificationRepository, never())
        .existsByBudgetIdAndTypeAndTitleStartingWith(
            budget.getId(),
            NotificationType.BUDGET_ALERT,
            BudgetAlertServiceImpl.WARNING_TITLE_PREFIX);

    // 130% does not duplicate
    when(transactionRepository.sumExpenseBetween(eq(userId), any(), any(), eq(null)))
        .thenReturn(new BigDecimal("1300000.00"));
    when(notificationRepository.existsByBudgetIdAndTypeAndTitleStartingWith(
            budget.getId(),
            NotificationType.BUDGET_ALERT,
            BudgetAlertServiceImpl.EXCEEDED_TITLE_PREFIX))
        .thenReturn(true);

    budgetAlertService.evaluateLockedBudget(budget);
    verify(notificationRepository).save(any());
  }

  @Test
  @DisplayName(
      "79.95% stays SAFE without rounding false positive, and alertThreshold=100 alerts only at >=100%")
  void shouldRespectExactThresholdAndThreshold100Boundary() {
    Budget budget80 =
        Budget.builder()
            .id(UUID.randomUUID())
            .user(user)
            .category(food)
            .month(10)
            .year(2026)
            .amountLimit(new BigDecimal("1000000.00"))
            .alertThreshold(80)
            .build();
    // 799,500 / 1,000,000 = 79.95% (rounds to 80.0% display, but exact ratio < 80%)
    when(transactionRepository.sumExpenseBetween(eq(userId), any(), any(), eq(food.getId())))
        .thenReturn(new BigDecimal("799500.00"));
    budgetAlertService.evaluateLockedBudget(budget80);
    verifyNoInteractions(notificationRepository);

    Budget budget100 =
        Budget.builder()
            .id(UUID.randomUUID())
            .user(user)
            .category(food)
            .month(10)
            .year(2026)
            .amountLimit(new BigDecimal("1000000.00"))
            .alertThreshold(100)
            .build();
    when(transactionRepository.sumExpenseBetween(eq(userId), any(), any(), eq(food.getId())))
        .thenReturn(new BigDecimal("999999.00"));
    budgetAlertService.evaluateLockedBudget(budget100);
    verifyNoInteractions(notificationRepository);

    when(transactionRepository.sumExpenseBetween(eq(userId), any(), any(), eq(food.getId())))
        .thenReturn(new BigDecimal("1000000.00"));
    when(notificationRepository.existsByBudgetIdAndTypeAndTitleStartingWith(
            budget100.getId(),
            NotificationType.BUDGET_ALERT,
            BudgetAlertServiceImpl.EXCEEDED_TITLE_PREFIX))
        .thenReturn(false);
    budgetAlertService.evaluateLockedBudget(budget100);

    ArgumentCaptor<Notification> captor = ArgumentCaptor.forClass(Notification.class);
    verify(notificationRepository).save(captor.capture());
    assertThat(captor.getValue().getTitle())
        .startsWith(BudgetAlertServiceImpl.EXCEEDED_TITLE_PREFIX);
  }
}
