package com.ninepaws.backend.services.impl;

import com.ninepaws.backend.dtos.budget.BudgetSummaryResponse;
import com.ninepaws.backend.dtos.dashboard.CategoryBreakdownItem;
import com.ninepaws.backend.dtos.dashboard.DashboardBudgetSummaryDto;
import com.ninepaws.backend.dtos.dashboard.DashboardResponse;
import com.ninepaws.backend.dtos.dashboard.DashboardSummaryDto;
import com.ninepaws.backend.dtos.dashboard.SpendingTrendDto;
import com.ninepaws.backend.dtos.dashboard.TrendPointDto;
import com.ninepaws.backend.entities.Budget;
import com.ninepaws.backend.enums.PeriodType;
import com.ninepaws.backend.enums.TransactionType;
import com.ninepaws.backend.exceptions.error.TransactionErrorCode;
import com.ninepaws.backend.repositories.BudgetRepository;
import com.ninepaws.backend.repositories.TransactionRepository;
import com.ninepaws.backend.repositories.projection.CategorySpendingProjection;
import com.ninepaws.backend.repositories.projection.MonthlyExpenseProjection;
import com.ninepaws.backend.repositories.projection.TransactionTypeTotalProjection;
import com.ninepaws.backend.services.DashboardService;
import com.ninepaws.backend.utils.MoneyUtils;
import com.ninepaws.backend.utils.PeriodUtils;
import com.ninepaws.backend.utils.PeriodUtils.InstantRange;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DashboardServiceImpl implements DashboardService {

  private static final BigDecimal ONE_HUNDRED = BigDecimal.valueOf(100);
  private static final BigDecimal ZERO_PERCENT = BigDecimal.ZERO.setScale(1, RoundingMode.HALF_UP);
  private static final int MONTHLY_TREND_MONTHS = 6;
  private static final int YEARLY_TREND_MONTHS = 12;

  private final TransactionRepository transactionRepository;
  private final BudgetRepository budgetRepository;
  private final Clock clock;

  @Autowired
  public DashboardServiceImpl(
      TransactionRepository transactionRepository, BudgetRepository budgetRepository) {
    this(transactionRepository, budgetRepository, Clock.system(PeriodUtils.BUSINESS_ZONE));
  }

  public DashboardServiceImpl(
      TransactionRepository transactionRepository, BudgetRepository budgetRepository, Clock clock) {
    this.transactionRepository = transactionRepository;
    this.budgetRepository = budgetRepository;
    this.clock = clock;
  }

  @Override
  @Transactional(readOnly = true)
  public DashboardResponse getDashboard(
      UUID userId, PeriodType periodType, Integer month, Integer year) {
    PeriodType targetPeriod = periodType != null ? periodType : PeriodType.MONTHLY;
    int targetYear = PeriodUtils.resolveYearOrDefault(year, clock);
    Integer targetMonth = null;

    InstantRange currentRange;
    InstantRange previousRange;

    if (targetPeriod == PeriodType.MONTHLY) {
      int resolvedMonth = PeriodUtils.resolveMonthOrDefault(month, clock);
      PeriodUtils.validateMonthYear(resolvedMonth, targetYear, TransactionErrorCode.INVALID_PERIOD);
      targetMonth = resolvedMonth;
      YearMonth currentYm = YearMonth.of(targetYear, resolvedMonth);
      YearMonth previousYm = currentYm.minusMonths(1);
      currentRange = PeriodUtils.monthRange(currentYm.getYear(), currentYm.getMonthValue());
      previousRange = PeriodUtils.monthRange(previousYm.getYear(), previousYm.getMonthValue());
    } else {
      PeriodUtils.validateYear(targetYear, TransactionErrorCode.INVALID_PERIOD);
      currentRange = PeriodUtils.yearRange(targetYear);
      previousRange = PeriodUtils.yearRange(targetYear - 1);
    }

    DashboardSummaryDto summary = buildSummary(userId, currentRange, previousRange);
    List<CategoryBreakdownItem> categoryBreakdown =
        buildCategoryBreakdown(userId, currentRange, summary.totalExpense());
    SpendingTrendDto trend = buildTrend(userId, targetPeriod, targetYear, targetMonth);

    DashboardBudgetSummaryDto budgetSummary =
        targetPeriod == PeriodType.MONTHLY
            ? buildMonthlyBudgetSummary(
                userId, targetYear, targetMonth, summary.totalExpense(), categoryBreakdown)
            : null;

    return new DashboardResponse(
        targetPeriod,
        targetMonth,
        targetYear,
        summary,
        categoryBreakdown.size(),
        categoryBreakdown,
        trend,
        budgetSummary);
  }

  private DashboardSummaryDto buildSummary(
      UUID userId, InstantRange currentRange, InstantRange previousRange) {
    Map<TransactionType, BigDecimal> currentTotals =
        toTypeMap(
            transactionRepository.summarizeAmountsByType(
                userId, currentRange.start(), currentRange.end()));
    Map<TransactionType, BigDecimal> previousTotals =
        toTypeMap(
            transactionRepository.summarizeAmountsByType(
                userId, previousRange.start(), previousRange.end()));

    BigDecimal totalExpense = currentTotals.get(TransactionType.EXPENSE);
    BigDecimal totalIncome = currentTotals.get(TransactionType.INCOME);
    BigDecimal previousExpense = previousTotals.get(TransactionType.EXPENSE);
    BigDecimal previousIncome = previousTotals.get(TransactionType.INCOME);

    return new DashboardSummaryDto(
        totalExpense,
        totalIncome,
        previousExpense,
        previousIncome,
        calculateChangePercent(totalExpense, previousExpense),
        calculateChangePercent(totalIncome, previousIncome));
  }

  private Map<TransactionType, BigDecimal> toTypeMap(
      List<TransactionTypeTotalProjection> projections) {
    Map<TransactionType, BigDecimal> result = new EnumMap<>(TransactionType.class);
    result.put(TransactionType.EXPENSE, MoneyUtils.ZERO);
    result.put(TransactionType.INCOME, MoneyUtils.ZERO);
    for (TransactionTypeTotalProjection proj : projections) {
      result.put(proj.getType(), MoneyUtils.scale(proj.getTotalAmount()));
    }
    return result;
  }

  private BigDecimal calculateChangePercent(BigDecimal current, BigDecimal previous) {
    if (previous.compareTo(BigDecimal.ZERO) > 0) {
      return current
          .subtract(previous)
          .multiply(ONE_HUNDRED)
          .divide(previous, 1, RoundingMode.HALF_UP);
    }
    if (current.compareTo(BigDecimal.ZERO) > 0) {
      return null;
    }
    return ZERO_PERCENT;
  }

  private List<CategoryBreakdownItem> buildCategoryBreakdown(
      UUID userId, InstantRange range, BigDecimal totalExpense) {
    List<CategorySpendingProjection> rows =
        transactionRepository.summarizeExpenseByCategory(userId, range.start(), range.end());
    if (rows.isEmpty()) {
      return List.of();
    }

    List<CategoryBreakdownItem> items = new ArrayList<>(rows.size());
    for (CategorySpendingProjection row : rows) {
      BigDecimal amount = MoneyUtils.scale(row.getTotalAmount());
      BigDecimal percentage =
          totalExpense.compareTo(BigDecimal.ZERO) > 0
              ? amount.multiply(ONE_HUNDRED).divide(totalExpense, 1, RoundingMode.HALF_UP)
              : ZERO_PERCENT;
      items.add(
          new CategoryBreakdownItem(
              row.getCategoryId(),
              row.getCategoryName(),
              row.getIconUrl(),
              row.getColorCode(),
              amount,
              percentage,
              row.getTransactionCount() != null ? row.getTransactionCount() : 0L));
    }
    return items;
  }

  private SpendingTrendDto buildTrend(
      UUID userId, PeriodType periodType, int targetYear, Integer targetMonth) {
    YearMonth startYm;
    int monthCount;
    if (periodType == PeriodType.MONTHLY) {
      YearMonth endYm = YearMonth.of(targetYear, targetMonth);
      startYm = endYm.minusMonths(MONTHLY_TREND_MONTHS - 1L);
      monthCount = MONTHLY_TREND_MONTHS;
    } else {
      startYm = YearMonth.of(targetYear, 1);
      monthCount = YEARLY_TREND_MONTHS;
    }
    YearMonth endYm = startYm.plusMonths(monthCount - 1L);
    InstantRange span = PeriodUtils.monthSpanRange(startYm, endYm);

    Map<YearMonth, BigDecimal> bucketMap = new HashMap<>();
    List<MonthlyExpenseProjection> buckets =
        transactionRepository.findMonthlyExpenseBuckets(userId, span.start(), span.end(), null);
    for (MonthlyExpenseProjection bucket : buckets) {
      bucketMap.put(
          YearMonth.of(bucket.getYear(), bucket.getMonth()),
          MoneyUtils.scale(bucket.getTotalAmount()));
    }

    List<TrendPointDto> points = new ArrayList<>(monthCount);
    BigDecimal sum = MoneyUtils.ZERO;
    for (int i = 0; i < monthCount; i++) {
      YearMonth ym = startYm.plusMonths(i);
      BigDecimal amount = bucketMap.getOrDefault(ym, MoneyUtils.ZERO);
      sum = sum.add(amount);
      points.add(
          new TrendPointDto(ym.getYear(), ym.getMonthValue(), "T" + ym.getMonthValue(), amount));
    }

    BigDecimal average = sum.divide(BigDecimal.valueOf(monthCount), 2, RoundingMode.HALF_UP);
    return new SpendingTrendDto(average, points);
  }

  private DashboardBudgetSummaryDto buildMonthlyBudgetSummary(
      UUID userId,
      int year,
      int month,
      BigDecimal totalMonthExpense,
      List<CategoryBreakdownItem> categoryBreakdown) {
    List<Budget> budgets =
        budgetRepository.findByUserIdAndMonthAndYearWithCategory(userId, month, year);
    if (budgets.isEmpty()) {
      return new DashboardBudgetSummaryDto(null, List.of());
    }

    Map<UUID, BigDecimal> spentByCategoryId = new HashMap<>();
    for (CategoryBreakdownItem item : categoryBreakdown) {
      spentByCategoryId.put(item.categoryId(), item.amount());
    }

    BudgetSummaryResponse totalBudget = null;
    List<BudgetSummaryResponse> categoryBudgets = new ArrayList<>();
    for (Budget budget : budgets) {
      if (budget.getCategory() == null) {
        totalBudget = BudgetSummaryResponse.of(budget, totalMonthExpense);
      } else {
        BigDecimal catSpent =
            spentByCategoryId.getOrDefault(budget.getCategory().getId(), MoneyUtils.ZERO);
        categoryBudgets.add(BudgetSummaryResponse.of(budget, catSpent));
      }
    }

    categoryBudgets.sort(
        Comparator.comparing(BudgetSummaryResponse::usedPercent, Comparator.reverseOrder())
            .thenComparing(BudgetSummaryResponse::remainingAmount)
            .thenComparing(BudgetSummaryResponse.byCategoryName()));

    List<BudgetSummaryResponse> topTwo =
        categoryBudgets.size() > 2
            ? List.copyOf(categoryBudgets.subList(0, 2))
            : List.copyOf(categoryBudgets);

    return new DashboardBudgetSummaryDto(totalBudget, topTwo);
  }
}
