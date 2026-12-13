package com.ninepaws.backend.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.when;

import com.ninepaws.backend.dtos.budget.BudgetSummaryResponse;
import com.ninepaws.backend.dtos.dashboard.DashboardResponse;
import com.ninepaws.backend.entities.Budget;
import com.ninepaws.backend.entities.Category;
import com.ninepaws.backend.entities.User;
import com.ninepaws.backend.enums.BudgetStatus;
import com.ninepaws.backend.enums.PeriodType;
import com.ninepaws.backend.enums.TransactionType;
import com.ninepaws.backend.exceptions.BaseAppException;
import com.ninepaws.backend.exceptions.error.TransactionErrorCode;
import com.ninepaws.backend.repositories.BudgetRepository;
import com.ninepaws.backend.repositories.TransactionRepository;
import com.ninepaws.backend.repositories.projection.CategorySpendingProjection;
import com.ninepaws.backend.repositories.projection.MonthlyExpenseProjection;
import com.ninepaws.backend.repositories.projection.TransactionTypeTotalProjection;
import com.ninepaws.backend.services.impl.DashboardServiceImpl;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class DashboardServiceTest {

  @Mock private TransactionRepository transactionRepository;
  @Mock private BudgetRepository budgetRepository;

  private DashboardServiceImpl dashboardService;
  private UUID userId;
  private User user;

  @BeforeEach
  void setUp() {
    Clock fixedClock =
        Clock.fixed(Instant.parse("2026-01-15T10:00:00Z"), ZoneId.of("Asia/Ho_Chi_Minh"));
    dashboardService =
        new DashboardServiceImpl(transactionRepository, budgetRepository, fixedClock);
    userId = UUID.randomUUID();
    user = User.builder().id(userId).email("mai@test.com").fullName("Mai").build();
  }

  @Test
  @DisplayName(
      "MONTHLY mode rolls Jan 2026 back to Dec 2025, handles previous==0 safely, returns full breakdown, 6-month trend, and top 2 category budgets")
  void shouldComputeMonthlyDashboardWithJanToDecRolloverAndZeroDivisionSafety() {
    Instant janStart = Instant.parse("2025-12-31T17:00:00Z");
    Instant febStart = Instant.parse("2026-01-31T17:00:00Z");
    Instant decStart = Instant.parse("2025-11-30T17:00:00Z");
    Instant augStart = Instant.parse("2025-07-31T17:00:00Z");

    // Current month (01/2026): Expense 1,500,000, Income 3,000,000
    when(transactionRepository.summarizeAmountsByType(userId, janStart, febStart))
        .thenReturn(
            List.of(
                typeTotal(TransactionType.EXPENSE, "1500000.00"),
                typeTotal(TransactionType.INCOME, "3000000.00")));
    // Previous month (12/2025): Expense 1,000,000, Income 0 -> incomeChangePercent MUST be null
    when(transactionRepository.summarizeAmountsByType(userId, decStart, janStart))
        .thenReturn(List.of(typeTotal(TransactionType.EXPENSE, "1000000.00")));

    UUID foodId = UUID.randomUUID();
    UUID shopId = UUID.randomUUID();
    UUID medId = UUID.randomUUID();
    when(transactionRepository.summarizeExpenseByCategory(userId, janStart, febStart))
        .thenReturn(
            List.of(
                catSpending(foodId, "Ẩm thực", "utensils", "#FF6B35", "900000.00", 5L),
                catSpending(shopId, "Mua sắm", "shopping-bag", "#EC4899", "450000.00", 2L),
                catSpending(medId, "Y tế", "heart", "#EF4444", "150000.00", 1L)));

    when(transactionRepository.findMonthlyExpenseBuckets(
            eq(userId), eq(augStart), eq(febStart), isNull()))
        .thenReturn(
            List.of(
                monthBucket(2025, 8, "600000.00"),
                monthBucket(2025, 10, "900000.00"),
                monthBucket(2025, 12, "1000000.00"),
                monthBucket(2026, 1, "1500000.00")));

    Category foodCat =
        Category.builder().id(foodId).name("Ẩm thực").type(TransactionType.EXPENSE).build();
    Category shopCat =
        Category.builder().id(shopId).name("Mua sắm").type(TransactionType.EXPENSE).build();
    Category medCat =
        Category.builder().id(medId).name("Y tế").type(TransactionType.EXPENSE).build();

    Budget totalBudget =
        Budget.builder()
            .id(UUID.randomUUID())
            .user(user)
            .category(null)
            .month(1)
            .year(2026)
            .amountLimit(new BigDecimal("2000000.00"))
            .alertThreshold(80)
            .build();
    Budget foodBudget =
        Budget.builder()
            .id(UUID.randomUUID())
            .user(user)
            .category(foodCat)
            .month(1)
            .year(2026)
            .amountLimit(new BigDecimal("1000000.00"))
            .alertThreshold(80)
            .build(); // 90.0% WARNING
    Budget shopBudget =
        Budget.builder()
            .id(UUID.randomUUID())
            .user(user)
            .category(shopCat)
            .month(1)
            .year(2026)
            .amountLimit(new BigDecimal("400000.00"))
            .alertThreshold(80)
            .build(); // 112.5% EXCEEDED
    Budget medBudget =
        Budget.builder()
            .id(UUID.randomUUID())
            .user(user)
            .category(medCat)
            .month(1)
            .year(2026)
            .amountLimit(new BigDecimal("500000.00"))
            .alertThreshold(80)
            .build(); // 30.0% SAFE

    when(budgetRepository.findByUserIdAndMonthAndYearWithCategory(userId, 1, 2026))
        .thenReturn(List.of(totalBudget, foodBudget, shopBudget, medBudget));

    DashboardResponse response = dashboardService.getDashboard(userId, PeriodType.MONTHLY, 1, 2026);

    assertThat(response.periodType()).isEqualTo(PeriodType.MONTHLY);
    assertThat(response.month()).isEqualTo(1);
    assertThat(response.year()).isEqualTo(2026);

    assertThat(response.summary().totalExpense()).isEqualByComparingTo("1500000.00");
    assertThat(response.summary().totalIncome()).isEqualByComparingTo("3000000.00");
    assertThat(response.summary().previousExpense()).isEqualByComparingTo("1000000.00");
    assertThat(response.summary().previousIncome()).isEqualByComparingTo("0.00");
    assertThat(response.summary().expenseChangePercent()).isEqualByComparingTo("50.0");
    assertThat(response.summary().incomeChangePercent()).isNull();

    assertThat(response.categoryCount()).isEqualTo(3);
    assertThat(response.categoryBreakdown()).hasSize(3);
    assertThat(response.categoryBreakdown().get(0).percentage()).isEqualByComparingTo("60.0");
    assertThat(response.categoryBreakdown().get(1).percentage()).isEqualByComparingTo("30.0");
    assertThat(response.categoryBreakdown().get(2).percentage()).isEqualByComparingTo("10.0");

    assertThat(response.trend().points()).hasSize(6);
    assertThat(response.trend().points())
        .extracting("label")
        .containsExactly("T8", "T9", "T10", "T11", "T12", "T1");
    assertThat(response.trend().points().get(1).totalExpense()).isEqualByComparingTo("0.00");
    assertThat(response.trend().averageExpense()).isEqualByComparingTo("666666.67");

    assertThat(response.budgetSummary()).isNotNull();
    BudgetSummaryResponse totalSummary = response.budgetSummary().totalBudget();
    assertThat(totalSummary.isTotalBudget()).isTrue();
    assertThat(totalSummary.usedPercent()).isEqualByComparingTo("75.0");
    assertThat(totalSummary.status()).isEqualTo(BudgetStatus.SAFE);

    assertThat(response.budgetSummary().topCategoryBudgets()).hasSize(2);
    assertThat(response.budgetSummary().topCategoryBudgets().get(0).category().id())
        .isEqualTo(shopId);
    assertThat(response.budgetSummary().topCategoryBudgets().get(0).status())
        .isEqualTo(BudgetStatus.EXCEEDED);
    assertThat(response.budgetSummary().topCategoryBudgets().get(1).category().id())
        .isEqualTo(foodId);
    assertThat(response.budgetSummary().topCategoryBudgets().get(1).status())
        .isEqualTo(BudgetStatus.WARNING);
  }

  @Test
  @DisplayName(
      "Both current and previous totals at 0 return 0.0 percentage change without dividing by zero")
  void shouldReturnZeroPercentWhenCurrentAndPreviousAreZero() {
    when(transactionRepository.summarizeAmountsByType(eq(userId), any(), any()))
        .thenReturn(List.of());
    when(transactionRepository.summarizeExpenseByCategory(eq(userId), any(), any()))
        .thenReturn(List.of());
    when(transactionRepository.findMonthlyExpenseBuckets(eq(userId), any(), any(), isNull()))
        .thenReturn(List.of());
    when(budgetRepository.findByUserIdAndMonthAndYearWithCategory(userId, 1, 2026))
        .thenReturn(List.of());

    // Default month/year from fixed UTC+7 clock (2026-01)
    DashboardResponse response = dashboardService.getDashboard(userId, null, null, null);

    assertThat(response.month()).isEqualTo(1);
    assertThat(response.year()).isEqualTo(2026);
    assertThat(response.summary().expenseChangePercent()).isEqualByComparingTo("0.0");
    assertThat(response.summary().incomeChangePercent()).isEqualByComparingTo("0.0");
    assertThat(response.categoryCount()).isZero();
    assertThat(response.categoryBreakdown()).isEmpty();
    assertThat(response.trend().averageExpense()).isEqualByComparingTo("0.00");
    assertThat(response.budgetSummary().totalBudget()).isNull();
    assertThat(response.budgetSummary().topCategoryBudgets()).isEmpty();
  }

  @Test
  @DisplayName(
      "YEARLY mode returns 12 months (T1..T12), year-over-year comparison, null month and null budgetSummary")
  void shouldComputeYearlyDashboardWithTwelveMonthsAndNullBudgetSummary() {
    Instant y2026Start = Instant.parse("2025-12-31T17:00:00Z");
    Instant y2027Start = Instant.parse("2026-12-31T17:00:00Z");
    Instant y2025Start = Instant.parse("2024-12-31T17:00:00Z");

    when(transactionRepository.summarizeAmountsByType(userId, y2026Start, y2027Start))
        .thenReturn(
            List.of(
                typeTotal(TransactionType.EXPENSE, "12000000.00"),
                typeTotal(TransactionType.INCOME, "24000000.00")));
    when(transactionRepository.summarizeAmountsByType(userId, y2025Start, y2026Start))
        .thenReturn(
            List.of(
                typeTotal(TransactionType.EXPENSE, "10000000.00"),
                typeTotal(TransactionType.INCOME, "20000000.00")));
    when(transactionRepository.summarizeExpenseByCategory(userId, y2026Start, y2027Start))
        .thenReturn(List.of());
    when(transactionRepository.findMonthlyExpenseBuckets(userId, y2026Start, y2027Start, null))
        .thenReturn(
            List.of(monthBucket(2026, 1, "6000000.00"), monthBucket(2026, 12, "6000000.00")));

    DashboardResponse response = dashboardService.getDashboard(userId, PeriodType.YEARLY, 99, 2026);

    assertThat(response.periodType()).isEqualTo(PeriodType.YEARLY);
    assertThat(response.month()).isNull();
    assertThat(response.year()).isEqualTo(2026);
    assertThat(response.budgetSummary()).isNull();
    assertThat(response.summary().expenseChangePercent()).isEqualByComparingTo("20.0");
    assertThat(response.summary().incomeChangePercent()).isEqualByComparingTo("20.0");
    assertThat(response.trend().points()).hasSize(12);
    assertThat(response.trend().points().get(0).label()).isEqualTo("T1");
    assertThat(response.trend().points().get(11).label()).isEqualTo("T12");
    assertThat(response.trend().averageExpense()).isEqualByComparingTo("1000000.00");
  }

  @Test
  @DisplayName("Invalid month in MONTHLY mode or invalid year throws TX_404 INVALID_PERIOD")
  void shouldRejectInvalidPeriod() {
    assertThatThrownBy(() -> dashboardService.getDashboard(userId, PeriodType.MONTHLY, 13, 2026))
        .isInstanceOf(BaseAppException.class)
        .extracting("errorCode")
        .isEqualTo(TransactionErrorCode.INVALID_PERIOD);

    assertThatThrownBy(() -> dashboardService.getDashboard(userId, PeriodType.YEARLY, null, 1999))
        .isInstanceOf(BaseAppException.class)
        .extracting("errorCode")
        .isEqualTo(TransactionErrorCode.INVALID_PERIOD);
  }

  private TransactionTypeTotalProjection typeTotal(TransactionType type, String amount) {
    return new TransactionTypeTotalProjection() {
      @Override
      public TransactionType getType() {
        return type;
      }

      @Override
      public BigDecimal getTotalAmount() {
        return new BigDecimal(amount);
      }
    };
  }

  private CategorySpendingProjection catSpending(
      UUID categoryId, String name, String icon, String color, String amount, long count) {
    return new CategorySpendingProjection() {
      @Override
      public UUID getCategoryId() {
        return categoryId;
      }

      @Override
      public String getCategoryName() {
        return name;
      }

      @Override
      public String getIconUrl() {
        return icon;
      }

      @Override
      public String getColorCode() {
        return color;
      }

      @Override
      public BigDecimal getTotalAmount() {
        return new BigDecimal(amount);
      }

      @Override
      public Long getTransactionCount() {
        return count;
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
