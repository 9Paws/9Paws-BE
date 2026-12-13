package com.ninepaws.backend.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ninepaws.backend.dtos.budget.BudgetDetailResponse;
import com.ninepaws.backend.dtos.budget.BudgetSummaryResponse;
import com.ninepaws.backend.dtos.budget.CategorySpendingTrendResponse;
import com.ninepaws.backend.dtos.budget.CreateBudgetRequest;
import com.ninepaws.backend.dtos.budget.MonthlyBudgetOverviewResponse;
import com.ninepaws.backend.dtos.budget.UpdateBudgetRequest;
import com.ninepaws.backend.entities.Budget;
import com.ninepaws.backend.entities.Category;
import com.ninepaws.backend.entities.Transaction;
import com.ninepaws.backend.entities.User;
import com.ninepaws.backend.entities.Wallet;
import com.ninepaws.backend.enums.BudgetSortBy;
import com.ninepaws.backend.enums.BudgetStatus;
import com.ninepaws.backend.enums.BudgetTransactionFilter;
import com.ninepaws.backend.enums.TransactionSource;
import com.ninepaws.backend.enums.TransactionType;
import com.ninepaws.backend.enums.WalletType;
import com.ninepaws.backend.exceptions.BaseAppException;
import com.ninepaws.backend.exceptions.error.BudgetErrorCode;
import com.ninepaws.backend.exceptions.error.CategoryErrorCode;
import com.ninepaws.backend.repositories.BudgetRepository;
import com.ninepaws.backend.repositories.CategoryRepository;
import com.ninepaws.backend.repositories.TransactionRepository;
import com.ninepaws.backend.repositories.UserRepository;
import com.ninepaws.backend.repositories.projection.CategorySpendingProjection;
import com.ninepaws.backend.repositories.projection.MonthlyExpenseProjection;
import com.ninepaws.backend.services.impl.BudgetServiceImpl;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;

@ExtendWith(MockitoExtension.class)
class BudgetServiceTest {

  @Mock private BudgetRepository budgetRepository;
  @Mock private CategoryRepository categoryRepository;
  @Mock private TransactionRepository transactionRepository;
  @Mock private UserRepository userRepository;
  @Mock private BudgetAlertService budgetAlertService;

  private BudgetServiceImpl budgetService;
  private UUID userId;
  private User user;
  private Category food;
  private Category transport;
  private Category salary;
  private Wallet wallet;

  @BeforeEach
  void setUp() {
    // Fixed date: 2026-10-08 10:00 UTC+7 -> days remaining in Oct 2026 = 31 - 8 = 23
    Clock fixedClock =
        Clock.fixed(Instant.parse("2026-10-08T03:00:00Z"), java.time.ZoneId.of("Asia/Ho_Chi_Minh"));
    budgetService =
        new BudgetServiceImpl(
            budgetRepository,
            categoryRepository,
            transactionRepository,
            userRepository,
            budgetAlertService,
            fixedClock);
    userId = UUID.randomUUID();
    user = User.builder().id(userId).fullName("Mai").email("mai@test.com").build();
    food =
        Category.builder()
            .id(UUID.randomUUID())
            .name("Ẩm thực")
            .type(TransactionType.EXPENSE)
            .iconUrl("utensils")
            .colorCode("#FF6B35")
            .build();
    transport =
        Category.builder()
            .id(UUID.randomUUID())
            .name("Di chuyển")
            .type(TransactionType.EXPENSE)
            .iconUrl("car")
            .colorCode("#3B82F6")
            .build();
    salary =
        Category.builder()
            .id(UUID.randomUUID())
            .name("Tiền lương")
            .type(TransactionType.INCOME)
            .build();
    wallet =
        Wallet.builder()
            .id(UUID.randomUUID())
            .user(user)
            .name("Ví chính")
            .type(WalletType.CASH)
            .balance(new BigDecimal("1000000.00"))
            .build();
  }

  @Test
  @DisplayName(
      "Creates Total and EXPENSE Category budgets, defaults threshold to 80, evaluates alerts")
  void shouldCreateTotalAndExpenseCategoryBudgetsAndEvaluateAlert() {
    when(budgetRepository.existsDuplicateBudget(userId, null, 10, 2026)).thenReturn(false);
    when(userRepository.findById(userId)).thenReturn(Optional.of(user));
    when(budgetRepository.saveAndFlush(any(Budget.class)))
        .thenAnswer(
            inv -> {
              Budget b = inv.getArgument(0);
              b.setId(UUID.randomUUID());
              return b;
            });
    when(budgetAlertService.evaluateLockedBudget(any(Budget.class)))
        .thenReturn(new BigDecimal("1700000.00"));

    BudgetSummaryResponse created =
        budgetService.createBudget(
            userId, new CreateBudgetRequest(null, 10, 2026, new BigDecimal("2000000"), null));

    assertThat(created.isTotalBudget()).isTrue();
    assertThat(created.alertThreshold()).isEqualTo(80);
    assertThat(created.spentAmount()).isEqualByComparingTo("1700000.00");
    assertThat(created.usedPercent()).isEqualByComparingTo("85.0");
    assertThat(created.status()).isEqualTo(BudgetStatus.WARNING);
    verify(budgetAlertService).evaluateLockedBudget(any(Budget.class));
    verify(transactionRepository, never()).sumExpenseBetween(any(), any(), any(), any());
  }

  @Test
  @DisplayName(
      "Rejects INCOME category (BUDGET_503), duplicate budget (BUDGET_502), invalid limit/threshold")
  void shouldRejectInvalidCreateRequests() {
    when(categoryRepository.findAvailableByIdForUser(salary.getId(), userId))
        .thenReturn(Optional.of(salary));
    assertThatThrownBy(
            () ->
                budgetService.createBudget(
                    userId,
                    new CreateBudgetRequest(
                        salary.getId(), 10, 2026, new BigDecimal("500000.00"), 80)))
        .isInstanceOf(BaseAppException.class)
        .extracting("errorCode")
        .isEqualTo(BudgetErrorCode.BUDGET_CATEGORY_MUST_BE_EXPENSE);

    when(categoryRepository.findAvailableByIdForUser(food.getId(), userId))
        .thenReturn(Optional.of(food));
    when(budgetRepository.existsDuplicateBudget(userId, food.getId(), 10, 2026)).thenReturn(true);
    assertThatThrownBy(
            () ->
                budgetService.createBudget(
                    userId,
                    new CreateBudgetRequest(
                        food.getId(), 10, 2026, new BigDecimal("500000.00"), 80)))
        .isInstanceOf(BaseAppException.class)
        .extracting("errorCode")
        .isEqualTo(BudgetErrorCode.BUDGET_ALREADY_EXISTS);

    assertThatThrownBy(
            () ->
                budgetService.createBudget(
                    userId, new CreateBudgetRequest(null, 10, 2026, new BigDecimal("0.00"), 80)))
        .isInstanceOf(BaseAppException.class)
        .extracting("errorCode")
        .isEqualTo(BudgetErrorCode.BUDGET_LIMIT_INVALID);

    assertThatThrownBy(
            () ->
                budgetService.createBudget(
                    userId,
                    new CreateBudgetRequest(
                        null, 10, 2026, new BigDecimal("10000000000000000.00"), 80)))
        .isInstanceOf(BaseAppException.class)
        .extracting("errorCode")
        .isEqualTo(BudgetErrorCode.BUDGET_LIMIT_INVALID);

    assertThatThrownBy(
            () ->
                budgetService.updateBudget(
                    userId,
                    UUID.randomUUID(),
                    new UpdateBudgetRequest(new BigDecimal("10000000000000000.00"), 80)))
        .isInstanceOf(BaseAppException.class)
        .extracting("errorCode")
        .isEqualTo(BudgetErrorCode.BUDGET_LIMIT_INVALID);

    assertThatThrownBy(
            () ->
                budgetService.createBudget(
                    userId,
                    new CreateBudgetRequest(null, 10, 2026, new BigDecimal("500000.00"), 101)))
        .isInstanceOf(BaseAppException.class)
        .extracting("errorCode")
        .isEqualTo(BudgetErrorCode.BUDGET_THRESHOLD_INVALID);

    UUID missingCatId = UUID.randomUUID();
    when(categoryRepository.findAvailableByIdForUser(missingCatId, userId))
        .thenReturn(Optional.empty());
    assertThatThrownBy(
            () ->
                budgetService.createBudget(
                    userId,
                    new CreateBudgetRequest(
                        missingCatId, 10, 2026, new BigDecimal("500000.00"), 80)))
        .isInstanceOf(BaseAppException.class)
        .extracting("errorCode")
        .isEqualTo(CategoryErrorCode.CATEGORY_NOT_FOUND);
  }

  @Test
  @DisplayName(
      "getMonthlyOverview calculates daysRemainingInMonth for past/current/future and sorts budgets")
  void shouldCalculateDaysRemainingAndSortMonthlyOverview() {
    Budget totalBudget =
        Budget.builder()
            .id(UUID.randomUUID())
            .user(user)
            .category(null)
            .month(10)
            .year(2026)
            .amountLimit(new BigDecimal("5000000.00"))
            .alertThreshold(80)
            .build();
    Budget foodBudget =
        Budget.builder()
            .id(UUID.randomUUID())
            .user(user)
            .category(food)
            .month(10)
            .year(2026)
            .amountLimit(new BigDecimal("1000000.00"))
            .alertThreshold(80)
            .build(); // spent 900k -> 90%, remaining 100k
    Budget transportBudget =
        Budget.builder()
            .id(UUID.randomUUID())
            .user(user)
            .category(transport)
            .month(10)
            .year(2026)
            .amountLimit(new BigDecimal("500000.00"))
            .alertThreshold(80)
            .build(); // spent 100k -> 20%, remaining 400k

    when(budgetRepository.findByUserIdAndMonthAndYearWithCategory(userId, 10, 2026))
        .thenReturn(List.of(totalBudget, transportBudget, foodBudget));
    when(transactionRepository.summarizeExpenseByCategory(eq(userId), any(), any()))
        .thenReturn(
            List.of(
                catSpending(food.getId(), "900000.00"),
                catSpending(transport.getId(), "100000.00")));

    // Current month (Oct 8 -> 23 days remaining), USED_PERCENT_DESC -> Food (90%), Transport (20%)
    MonthlyBudgetOverviewResponse currentOverview =
        budgetService.getMonthlyOverview(userId, 10, 2026, BudgetSortBy.USED_PERCENT_DESC);
    assertThat(currentOverview.daysRemainingInMonth()).isEqualTo(23);
    assertThat(currentOverview.totalBudget().spentAmount()).isEqualByComparingTo("1000000.00");
    assertThat(currentOverview.categoryBudgets())
        .extracting(b -> b.category().name())
        .containsExactly("Ẩm thực", "Di chuyển");

    // NAME_ASC (input unordered: transport before food -> sorted food ("Ẩm thực") before transport
    // ("Di chuyển")) & REMAINING_ASC
    MonthlyBudgetOverviewResponse nameOverview =
        budgetService.getMonthlyOverview(userId, 10, 2026, BudgetSortBy.NAME_ASC);
    assertThat(nameOverview.categoryBudgets())
        .extracting(b -> b.category().name())
        .containsExactly("Ẩm thực", "Di chuyển");

    MonthlyBudgetOverviewResponse remainingOverview =
        budgetService.getMonthlyOverview(userId, 10, 2026, BudgetSortBy.REMAINING_ASC);
    assertThat(remainingOverview.categoryBudgets())
        .extracting(b -> b.category().name())
        .containsExactly("Ẩm thực", "Di chuyển");

    // Past month (Sep 2026 -> 0), Future month (Nov 2026 -> 30)
    when(budgetRepository.findByUserIdAndMonthAndYearWithCategory(userId, 9, 2026))
        .thenReturn(List.of());
    when(budgetRepository.findByUserIdAndMonthAndYearWithCategory(userId, 11, 2026))
        .thenReturn(List.of());
    assertThat(
            budgetService
                .getMonthlyOverview(userId, 9, 2026, BudgetSortBy.NAME_ASC)
                .daysRemainingInMonth())
        .isZero();
    assertThat(
            budgetService
                .getMonthlyOverview(userId, 11, 2026, BudgetSortBy.NAME_ASC)
                .daysRemainingInMonth())
        .isEqualTo(30);
  }

  @Test
  @DisplayName(
      "getCategorySpendingTrend excludes target month M and averages ONLY non-zero months in M-5..M-1")
  void shouldAverageOnlyNonZeroPreviousFiveMonthsExcludingTargetMonth() {
    when(categoryRepository.findAvailableByIdForUser(food.getId(), userId))
        .thenReturn(Optional.of(food));
    // M=10/2026. Prior 5 months M-5..M-1 = T5..T9: [0, 62000, 0, 0, 35600]. M=100000 must be
    // ignored in average!
    when(transactionRepository.findMonthlyExpenseBuckets(
            eq(userId), any(), any(), eq(food.getId())))
        .thenReturn(
            List.of(
                monthBucket(2026, 6, "62000.00"),
                monthBucket(2026, 9, "35600.00"),
                monthBucket(2026, 10, "100000.00")));

    CategorySpendingTrendResponse trend =
        budgetService.getCategorySpendingTrend(userId, food.getId(), 10, 2026);

    assertThat(trend.points()).hasSize(6);
    assertThat(trend.points())
        .extracting("label")
        .containsExactly("Th 5", "Th 6", "Th 7", "Th 8", "Th 9", "Th 10");
    // (62000 + 35600) / 2 = 48800.00
    assertThat(trend.averageFivePreviousMonths()).isEqualByComparingTo("48800.00");

    // All zero prior 5 months -> 0.00 even if target month has spending
    when(transactionRepository.findMonthlyExpenseBuckets(eq(userId), any(), any(), eq(null)))
        .thenReturn(List.of(monthBucket(2026, 10, "500000.00")));
    CategorySpendingTrendResponse zeroTrend =
        budgetService.getCategorySpendingTrend(userId, null, 10, 2026);
    assertThat(zeroTrend.categoryId()).isNull();
    assertThat(zeroTrend.averageFivePreviousMonths()).isEqualByComparingTo("0.00");
  }

  @Test
  @DisplayName(
      "getBudgetDetail handles ALL daily groups and LARGE (>= 20% or top-5 fallback) sorted amount DESC")
  void shouldReturnDetailWithLargeFilterAndTop5Fallback() {
    Budget budget =
        Budget.builder()
            .id(UUID.randomUUID())
            .user(user)
            .category(food)
            .month(10)
            .year(2026)
            .amountLimit(new BigDecimal("1000000.00"))
            .alertThreshold(80)
            .build(); // 20% = 200,000

    when(budgetRepository.findByIdAndUserIdWithCategory(budget.getId(), userId))
        .thenReturn(Optional.of(budget));
    when(transactionRepository.findMonthlyExpenseBuckets(
            eq(userId), any(), any(), eq(food.getId())))
        .thenReturn(List.of());

    // First dataset: has 1 tx >= 200k (250k) and 1 small tx (50k)
    Transaction bigTx = tx("250000.00", Instant.parse("2026-10-05T05:00:00Z"));
    Transaction smallTx = tx("50000.00", Instant.parse("2026-10-05T02:00:00Z"));
    when(transactionRepository.findExpenseTransactionsForBudget(
            eq(userId), any(), any(), eq(food.getId())))
        .thenReturn(List.of(bigTx, smallTx));

    BudgetDetailResponse allDetail =
        budgetService.getBudgetDetail(userId, budget.getId(), BudgetTransactionFilter.ALL);
    assertThat(allDetail.dailyGroups()).hasSize(1);
    assertThat(allDetail.dailyGroups().getFirst().transactions()).hasSize(2);
    assertThat(allDetail.largeTransactions()).isEmpty();

    // LARGE mode uses SQL aggregate + SQL threshold query without loading all monthly entities
    when(transactionRepository.sumExpenseBetween(eq(userId), any(), any(), eq(food.getId())))
        .thenReturn(new BigDecimal("300000.00"));
    when(transactionRepository.findLargeExpenseTransactionsForBudget(
            eq(userId), any(), any(), eq(food.getId()), eq(new BigDecimal("200000.00"))))
        .thenReturn(List.of(bigTx));

    BudgetDetailResponse largeDetail =
        budgetService.getBudgetDetail(userId, budget.getId(), BudgetTransactionFilter.LARGE);
    assertThat(largeDetail.dailyGroups()).isEmpty();
    assertThat(largeDetail.largeTransactions()).hasSize(1);
    assertThat(largeDetail.largeTransactions().getFirst().amount())
        .isEqualByComparingTo("250000.00");
    assertThat(largeDetail.budget().spentAmount()).isEqualByComparingTo("300000.00");

    // Fallback: none >= 200k -> queries SQL top-5 via PageRequest(0, 5)
    List<Transaction> topFive =
        List.of(
            tx("60000.00", Instant.parse("2026-10-02T01:00:00Z")),
            tx("50000.00", Instant.parse("2026-10-04T01:00:00Z")),
            tx("40000.00", Instant.parse("2026-10-06T01:00:00Z")),
            tx("30000.00", Instant.parse("2026-10-03T01:00:00Z")),
            tx("20000.00", Instant.parse("2026-10-05T01:00:00Z")));
    when(transactionRepository.sumExpenseBetween(eq(userId), any(), any(), eq(food.getId())))
        .thenReturn(new BigDecimal("210000.00"));
    when(transactionRepository.findLargeExpenseTransactionsForBudget(
            eq(userId), any(), any(), eq(food.getId()), eq(new BigDecimal("200000.00"))))
        .thenReturn(List.of());
    when(transactionRepository.findTopExpenseTransactionsForBudget(
            eq(userId), any(), any(), eq(food.getId()), eq(PageRequest.of(0, 5))))
        .thenReturn(topFive);

    BudgetDetailResponse fallbackDetail =
        budgetService.getBudgetDetail(userId, budget.getId(), BudgetTransactionFilter.LARGE);
    assertThat(fallbackDetail.largeTransactions()).hasSize(5);
    assertThat(fallbackDetail.largeTransactions())
        .extracting(t -> t.amount().toPlainString())
        .containsExactly("60000.00", "50000.00", "40000.00", "30000.00", "20000.00");

    // Zero spending short-circuits before querying large/top-5 transactions
    when(transactionRepository.sumExpenseBetween(eq(userId), any(), any(), eq(food.getId())))
        .thenReturn(BigDecimal.ZERO);
    BudgetDetailResponse zeroDetail =
        budgetService.getBudgetDetail(userId, budget.getId(), BudgetTransactionFilter.LARGE);
    assertThat(zeroDetail.largeTransactions()).isEmpty();

    // findExpenseTransactionsForBudget was only invoked ONCE (for ALL mode), never for LARGE!
    verify(transactionRepository).findExpenseTransactionsForBudget(any(), any(), any(), any());
  }

  @Test
  @DisplayName(
      "updateBudget locks budget and triggers evaluateLockedBudget; deleteBudget checks ownership")
  void shouldUpdateAndDeleteBudgetSafely() {
    UUID budgetId = UUID.randomUUID();
    Budget budget =
        Budget.builder()
            .id(budgetId)
            .user(user)
            .category(food)
            .month(10)
            .year(2026)
            .amountLimit(new BigDecimal("2000000.00"))
            .alertThreshold(80)
            .build();

    when(budgetRepository.findByIdAndUserIdForUpdate(budgetId, userId))
        .thenReturn(Optional.of(budget));
    when(budgetRepository.saveAndFlush(budget)).thenReturn(budget);
    when(budgetAlertService.evaluateLockedBudget(budget)).thenReturn(new BigDecimal("900000.00"));

    BudgetSummaryResponse updated =
        budgetService.updateBudget(
            userId, budgetId, new UpdateBudgetRequest(new BigDecimal("1000000.00"), null));

    assertThat(updated.amountLimit()).isEqualByComparingTo("1000000.00");
    assertThat(updated.alertThreshold()).isEqualTo(80);
    assertThat(updated.status()).isEqualTo(BudgetStatus.WARNING);
    verify(budgetAlertService).evaluateLockedBudget(budget);
    verify(transactionRepository, never()).sumExpenseBetween(any(), any(), any(), any());

    budgetService.deleteBudget(userId, budgetId);
    verify(budgetRepository).delete(budget);
  }

  @Test
  @DisplayName(
      "createBudget maps ONLY uq_budgets_user_category_month_year DataIntegrityViolationException to BUDGET_502 and rethrows unrelated integrity errors")
  void shouldMapOnlyUniqueConstraintViolationToAlreadyExists() {
    when(budgetRepository.existsDuplicateBudget(userId, null, 10, 2026)).thenReturn(false);
    when(userRepository.findById(userId)).thenReturn(Optional.of(user));

    ConstraintViolationException dupConstraint =
        new ConstraintViolationException(
            "could not execute statement",
            new SQLException(
                "ERROR: duplicate key value violates unique constraint \"uq_budgets_user_category_month_year\""),
            "uq_budgets_user_category_month_year");
    when(budgetRepository.saveAndFlush(any(Budget.class)))
        .thenThrow(new DataIntegrityViolationException("duplicate budget", dupConstraint));

    assertThatThrownBy(
            () ->
                budgetService.createBudget(
                    userId,
                    new CreateBudgetRequest(null, 10, 2026, new BigDecimal("500000.00"), 80)))
        .isInstanceOf(BaseAppException.class)
        .extracting("errorCode")
        .isEqualTo(BudgetErrorCode.BUDGET_ALREADY_EXISTS);

    DataIntegrityViolationException unrelatedError =
        new DataIntegrityViolationException(
            "unexpected fk violation", new SQLException("violates foreign key constraint"));
    when(budgetRepository.saveAndFlush(any(Budget.class))).thenThrow(unrelatedError);

    assertThatThrownBy(
            () ->
                budgetService.createBudget(
                    userId,
                    new CreateBudgetRequest(null, 10, 2026, new BigDecimal("500000.00"), 80)))
        .isSameAs(unrelatedError);
  }

  @Test
  @DisplayName(
      "getBudgetDetail supports Total Budget (categoryId == null) in BOTH ALL and LARGE modes")
  void shouldSupportTotalBudgetDetailWithAllAndLargeFilters() {
    Budget totalBudget =
        Budget.builder()
            .id(UUID.randomUUID())
            .user(user)
            .category(null)
            .month(10)
            .year(2026)
            .amountLimit(new BigDecimal("1000000.00"))
            .alertThreshold(80)
            .build();

    when(budgetRepository.findByIdAndUserIdWithCategory(totalBudget.getId(), userId))
        .thenReturn(Optional.of(totalBudget));
    when(transactionRepository.findMonthlyExpenseBuckets(eq(userId), any(), any(), eq(null)))
        .thenReturn(List.of(monthBucket(2026, 9, "300000.00"), monthBucket(2026, 10, "450000.00")));
    Transaction bigTx = tx("400000.00", Instant.parse("2026-10-05T05:00:00Z"));
    Transaction smallTx = tx("50000.00", Instant.parse("2026-10-06T05:00:00Z"));
    when(transactionRepository.findExpenseTransactionsForBudget(eq(userId), any(), any(), eq(null)))
        .thenReturn(List.of(smallTx, bigTx));

    BudgetDetailResponse allDetail =
        budgetService.getBudgetDetail(userId, totalBudget.getId(), BudgetTransactionFilter.ALL);
    assertThat(allDetail.budget().isTotalBudget()).isTrue();
    assertThat(allDetail.sixMonthTrend().categoryId()).isNull();
    assertThat(allDetail.sixMonthTrend().categoryName()).isEqualTo("Tổng chi tiêu");
    assertThat(allDetail.sixMonthTrend().averageFivePreviousMonths())
        .isEqualByComparingTo("300000.00");
    assertThat(allDetail.dailyGroups()).hasSize(2);

    when(transactionRepository.sumExpenseBetween(eq(userId), any(), any(), eq(null)))
        .thenReturn(new BigDecimal("450000.00"));
    when(transactionRepository.findLargeExpenseTransactionsForBudget(
            eq(userId), any(), any(), eq(null), eq(new BigDecimal("200000.00"))))
        .thenReturn(List.of(bigTx));

    BudgetDetailResponse largeDetail =
        budgetService.getBudgetDetail(userId, totalBudget.getId(), BudgetTransactionFilter.LARGE);
    assertThat(largeDetail.dailyGroups()).isEmpty();
    assertThat(largeDetail.largeTransactions()).hasSize(1);
    assertThat(largeDetail.largeTransactions().getFirst().amount())
        .isEqualByComparingTo("400000.00");
  }

  @Test
  @DisplayName(
      "getMonthlyOverview short-circuits without querying expense aggregates when no budgets exist")
  void shouldShortCircuitSummarizeWhenNoBudgetsExistInMonth() {
    when(budgetRepository.findByUserIdAndMonthAndYearWithCategory(userId, 12, 2026))
        .thenReturn(List.of());

    MonthlyBudgetOverviewResponse overview =
        budgetService.getMonthlyOverview(userId, 12, 2026, BudgetSortBy.NAME_ASC);

    assertThat(overview.totalBudget()).isNull();
    assertThat(overview.categoryBudgetCount()).isZero();
    assertThat(overview.categoryBudgets()).isEmpty();
    verify(transactionRepository, never()).summarizeExpenseByCategory(any(), any(), any());
  }

  private Transaction tx(String amount, Instant date) {
    return Transaction.builder()
        .id(UUID.randomUUID())
        .wallet(wallet)
        .category(food)
        .type(TransactionType.EXPENSE)
        .amount(new BigDecimal(amount))
        .transactionDate(date)
        .source(TransactionSource.MANUAL)
        .build();
  }

  private CategorySpendingProjection catSpending(UUID catId, String amount) {
    return new CategorySpendingProjection() {
      @Override
      public UUID getCategoryId() {
        return catId;
      }

      @Override
      public String getCategoryName() {
        return "Cat";
      }

      @Override
      public String getIconUrl() {
        return null;
      }

      @Override
      public String getColorCode() {
        return null;
      }

      @Override
      public BigDecimal getTotalAmount() {
        return new BigDecimal(amount);
      }

      @Override
      public Long getTransactionCount() {
        return 1L;
      }
    };
  }

  private MonthlyExpenseProjection monthBucket(int year, int month, String amount) {
    return new MonthlyExpenseProjection() {
      @Override
      public Integer getYear() {
        return year;
      }

      @Override
      public Integer getMonth() {
        return month;
      }

      @Override
      public BigDecimal getTotalAmount() {
        return new BigDecimal(amount);
      }
    };
  }
}
