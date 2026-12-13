package com.ninepaws.backend.services.impl;

import com.ninepaws.backend.dtos.budget.BudgetDetailResponse;
import com.ninepaws.backend.dtos.budget.BudgetSummaryResponse;
import com.ninepaws.backend.dtos.budget.CategorySpendingTrendResponse;
import com.ninepaws.backend.dtos.budget.CreateBudgetRequest;
import com.ninepaws.backend.dtos.budget.MonthlyBudgetOverviewResponse;
import com.ninepaws.backend.dtos.budget.UpdateBudgetRequest;
import com.ninepaws.backend.dtos.dashboard.TrendPointDto;
import com.ninepaws.backend.dtos.transaction.DailyTransactionGroupResponse;
import com.ninepaws.backend.dtos.transaction.TransactionResponse;
import com.ninepaws.backend.entities.Budget;
import com.ninepaws.backend.entities.Category;
import com.ninepaws.backend.entities.Transaction;
import com.ninepaws.backend.entities.User;
import com.ninepaws.backend.enums.BudgetSortBy;
import com.ninepaws.backend.enums.BudgetTransactionFilter;
import com.ninepaws.backend.enums.TransactionType;
import com.ninepaws.backend.exceptions.BaseAppException;
import com.ninepaws.backend.exceptions.error.BudgetErrorCode;
import com.ninepaws.backend.exceptions.error.CategoryErrorCode;
import com.ninepaws.backend.exceptions.error.UserErrorCode;
import com.ninepaws.backend.repositories.BudgetRepository;
import com.ninepaws.backend.repositories.CategoryRepository;
import com.ninepaws.backend.repositories.TransactionRepository;
import com.ninepaws.backend.repositories.UserRepository;
import com.ninepaws.backend.repositories.projection.CategorySpendingProjection;
import com.ninepaws.backend.repositories.projection.MonthlyExpenseProjection;
import com.ninepaws.backend.services.BudgetAlertService;
import com.ninepaws.backend.services.BudgetService;
import com.ninepaws.backend.utils.MoneyUtils;
import com.ninepaws.backend.utils.PeriodUtils;
import com.ninepaws.backend.utils.PeriodUtils.InstantRange;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BudgetServiceImpl implements BudgetService {

  private static final int DEFAULT_ALERT_THRESHOLD = 80;
  private static final int TREND_MONTH_COUNT = 6;
  private static final BigDecimal MIN_AMOUNT_LIMIT = new BigDecimal("0.01");
  private static final BigDecimal MAX_AMOUNT_LIMIT = new BigDecimal("9999999999999999.99");
  private static final BigDecimal LARGE_TX_RATIO = new BigDecimal("0.20");
  private static final int LARGE_TX_FALLBACK_LIMIT = 5;
  private static final String BUDGET_UNIQUE_CONSTRAINT = "uq_budgets_user_category_month_year";

  private final BudgetRepository budgetRepository;
  private final CategoryRepository categoryRepository;
  private final TransactionRepository transactionRepository;
  private final UserRepository userRepository;
  private final BudgetAlertService budgetAlertService;
  private final Clock clock;

  @Autowired
  public BudgetServiceImpl(
      BudgetRepository budgetRepository,
      CategoryRepository categoryRepository,
      TransactionRepository transactionRepository,
      UserRepository userRepository,
      BudgetAlertService budgetAlertService) {
    this(
        budgetRepository,
        categoryRepository,
        transactionRepository,
        userRepository,
        budgetAlertService,
        Clock.system(PeriodUtils.BUSINESS_ZONE));
  }

  public BudgetServiceImpl(
      BudgetRepository budgetRepository,
      CategoryRepository categoryRepository,
      TransactionRepository transactionRepository,
      UserRepository userRepository,
      BudgetAlertService budgetAlertService,
      Clock clock) {
    this.budgetRepository = budgetRepository;
    this.categoryRepository = categoryRepository;
    this.transactionRepository = transactionRepository;
    this.userRepository = userRepository;
    this.budgetAlertService = budgetAlertService;
    this.clock = clock;
  }

  @Override
  @Transactional(readOnly = true)
  public MonthlyBudgetOverviewResponse getMonthlyOverview(
      UUID userId, Integer month, Integer year, BudgetSortBy sortBy) {
    int targetMonth = PeriodUtils.resolveMonthOrDefault(month, clock);
    int targetYear = PeriodUtils.resolveYearOrDefault(year, clock);
    PeriodUtils.validateMonthYear(targetMonth, targetYear, BudgetErrorCode.BUDGET_INVALID_PERIOD);
    BudgetSortBy effectiveSort = sortBy != null ? sortBy : BudgetSortBy.NAME_ASC;

    int daysRemaining = PeriodUtils.daysRemainingInMonth(targetYear, targetMonth, clock);
    List<Budget> budgets =
        budgetRepository.findByUserIdAndMonthAndYearWithCategory(userId, targetMonth, targetYear);
    if (budgets.isEmpty()) {
      return new MonthlyBudgetOverviewResponse(
          targetMonth, targetYear, daysRemaining, null, 0, List.of());
    }

    InstantRange range = PeriodUtils.monthRange(targetYear, targetMonth);
    List<CategorySpendingProjection> categorySpendings =
        transactionRepository.summarizeExpenseByCategory(userId, range.start(), range.end());

    Map<UUID, BigDecimal> spentByCategoryId = new HashMap<>();
    BigDecimal totalMonthSpent = MoneyUtils.ZERO;
    for (CategorySpendingProjection row : categorySpendings) {
      BigDecimal amount = MoneyUtils.scale(row.getTotalAmount());
      spentByCategoryId.put(row.getCategoryId(), amount);
      totalMonthSpent = totalMonthSpent.add(amount);
    }

    BudgetSummaryResponse totalBudget = null;
    List<BudgetSummaryResponse> categoryBudgets = new ArrayList<>();
    for (Budget budget : budgets) {
      if (budget.getCategory() == null) {
        totalBudget = BudgetSummaryResponse.of(budget, totalMonthSpent);
      } else {
        BigDecimal catSpent =
            spentByCategoryId.getOrDefault(budget.getCategory().getId(), MoneyUtils.ZERO);
        categoryBudgets.add(BudgetSummaryResponse.of(budget, catSpent));
      }
    }

    categoryBudgets.sort(budgetComparator(effectiveSort));

    return new MonthlyBudgetOverviewResponse(
        targetMonth,
        targetYear,
        daysRemaining,
        totalBudget,
        categoryBudgets.size(),
        List.copyOf(categoryBudgets));
  }

  @Override
  @Transactional(readOnly = true)
  public CategorySpendingTrendResponse getCategorySpendingTrend(
      UUID userId, UUID categoryId, Integer month, Integer year) {
    int targetMonth = PeriodUtils.resolveMonthOrDefault(month, clock);
    int targetYear = PeriodUtils.resolveYearOrDefault(year, clock);
    PeriodUtils.validateMonthYear(targetMonth, targetYear, BudgetErrorCode.BUDGET_INVALID_PERIOD);

    Category category = resolveExpenseCategory(userId, categoryId);
    return buildCategoryTrend(userId, category, targetMonth, targetYear);
  }

  @Override
  @Transactional(readOnly = true)
  public BudgetDetailResponse getBudgetDetail(
      UUID userId, UUID budgetId, BudgetTransactionFilter filter) {
    BudgetTransactionFilter effectiveFilter = filter != null ? filter : BudgetTransactionFilter.ALL;
    Budget budget =
        budgetRepository
            .findByIdAndUserIdWithCategory(budgetId, userId)
            .orElseThrow(() -> new BaseAppException(BudgetErrorCode.BUDGET_NOT_FOUND));

    InstantRange range = PeriodUtils.monthRange(budget.getYear(), budget.getMonth());
    UUID categoryId = budget.getCategory() != null ? budget.getCategory().getId() : null;

    BigDecimal totalSpent;
    List<DailyTransactionGroupResponse> dailyGroups = List.of();
    List<TransactionResponse> largeTransactions = List.of();

    if (effectiveFilter == BudgetTransactionFilter.ALL) {
      List<Transaction> transactions =
          transactionRepository.findExpenseTransactionsForBudget(
              userId, range.start(), range.end(), categoryId);
      totalSpent = MoneyUtils.ZERO;
      for (Transaction tx : transactions) {
        totalSpent = totalSpent.add(tx.getAmount());
      }
      dailyGroups = groupTransactionsByDate(transactions);
    } else {
      totalSpent =
          MoneyUtils.scale(
              transactionRepository.sumExpenseBetween(
                  userId, range.start(), range.end(), categoryId));
      if (totalSpent.compareTo(BigDecimal.ZERO) > 0) {
        BigDecimal threshold = MoneyUtils.scale(budget.getAmountLimit().multiply(LARGE_TX_RATIO));
        List<Transaction> overThreshold =
            transactionRepository.findLargeExpenseTransactionsForBudget(
                userId, range.start(), range.end(), categoryId, threshold);
        List<Transaction> selected =
            overThreshold.isEmpty()
                ? transactionRepository.findTopExpenseTransactionsForBudget(
                    userId,
                    range.start(),
                    range.end(),
                    categoryId,
                    PageRequest.of(0, LARGE_TX_FALLBACK_LIMIT))
                : overThreshold;
        largeTransactions = selected.stream().map(TransactionResponse::from).toList();
      }
    }

    BudgetSummaryResponse budgetSummary = BudgetSummaryResponse.of(budget, totalSpent);
    CategorySpendingTrendResponse sixMonthTrend =
        buildCategoryTrend(userId, budget.getCategory(), budget.getMonth(), budget.getYear());

    return new BudgetDetailResponse(
        budgetSummary, sixMonthTrend, effectiveFilter, dailyGroups, largeTransactions);
  }

  @Override
  @Transactional
  public BudgetSummaryResponse createBudget(UUID userId, CreateBudgetRequest request) {
    if (request.month() == null || request.year() == null) {
      throw new BaseAppException(BudgetErrorCode.BUDGET_INVALID_PERIOD);
    }
    PeriodUtils.validateMonthYear(
        request.month(), request.year(), BudgetErrorCode.BUDGET_INVALID_PERIOD);

    BigDecimal validatedLimit = validateAmountLimit(request.amountLimit());
    int threshold = validateAlertThreshold(request.alertThreshold());

    Category category = resolveExpenseCategory(userId, request.categoryId());
    if (budgetRepository.existsDuplicateBudget(
        userId, request.categoryId(), request.month(), request.year())) {
      throw new BaseAppException(BudgetErrorCode.BUDGET_ALREADY_EXISTS);
    }

    User user =
        userRepository
            .findById(userId)
            .orElseThrow(() -> new BaseAppException(UserErrorCode.USER_NOT_FOUND));

    Budget budget =
        Budget.builder()
            .user(user)
            .category(category)
            .month(request.month())
            .year(request.year())
            .amountLimit(validatedLimit)
            .alertThreshold(threshold)
            .build();

    Budget saved;
    try {
      saved = budgetRepository.saveAndFlush(budget);
    } catch (DataIntegrityViolationException ex) {
      if (isBudgetUniqueConstraintViolation(ex)) {
        throw new BaseAppException(BudgetErrorCode.BUDGET_ALREADY_EXISTS);
      }
      throw ex;
    }

    BigDecimal spent = budgetAlertService.evaluateLockedBudget(saved);
    return BudgetSummaryResponse.of(saved, spent);
  }

  @Override
  @Transactional
  public BudgetSummaryResponse updateBudget(
      UUID userId, UUID budgetId, UpdateBudgetRequest request) {
    BigDecimal validatedLimit = validateAmountLimit(request.amountLimit());
    Integer thresholdUpdate =
        request.alertThreshold() != null ? validateAlertThreshold(request.alertThreshold()) : null;

    Budget budget =
        budgetRepository
            .findByIdAndUserIdForUpdate(budgetId, userId)
            .orElseThrow(() -> new BaseAppException(BudgetErrorCode.BUDGET_NOT_FOUND));

    budget.setAmountLimit(validatedLimit);
    if (thresholdUpdate != null) {
      budget.setAlertThreshold(thresholdUpdate);
    }

    Budget saved = budgetRepository.saveAndFlush(budget);
    BigDecimal spent = budgetAlertService.evaluateLockedBudget(saved);
    return BudgetSummaryResponse.of(saved, spent);
  }

  @Override
  @Transactional
  public void deleteBudget(UUID userId, UUID budgetId) {
    Budget budget =
        budgetRepository
            .findByIdAndUserIdForUpdate(budgetId, userId)
            .orElseThrow(() -> new BaseAppException(BudgetErrorCode.BUDGET_NOT_FOUND));
    budgetRepository.delete(budget);
  }

  private Category resolveExpenseCategory(UUID userId, UUID categoryId) {
    if (categoryId == null) {
      return null;
    }
    Category category =
        categoryRepository
            .findAvailableByIdForUser(categoryId, userId)
            .orElseThrow(() -> new BaseAppException(CategoryErrorCode.CATEGORY_NOT_FOUND));
    if (category.getType() != TransactionType.EXPENSE) {
      throw new BaseAppException(BudgetErrorCode.BUDGET_CATEGORY_MUST_BE_EXPENSE);
    }
    return category;
  }

  private BigDecimal validateAmountLimit(BigDecimal amountLimit) {
    if (amountLimit == null
        || amountLimit.compareTo(MIN_AMOUNT_LIMIT) < 0
        || amountLimit.compareTo(MAX_AMOUNT_LIMIT) > 0
        || amountLimit.stripTrailingZeros().scale() > 2) {
      throw new BaseAppException(BudgetErrorCode.BUDGET_LIMIT_INVALID);
    }
    return MoneyUtils.scale(amountLimit);
  }

  private boolean isBudgetUniqueConstraintViolation(DataIntegrityViolationException ex) {
    Throwable current = ex;
    while (current != null) {
      if (current instanceof ConstraintViolationException cve
          && cve.getConstraintName() != null
          && cve.getConstraintName().toLowerCase(Locale.ROOT).contains(BUDGET_UNIQUE_CONSTRAINT)) {
        return true;
      }
      String msg = current.getMessage();
      if (msg != null && msg.toLowerCase(Locale.ROOT).contains(BUDGET_UNIQUE_CONSTRAINT)) {
        return true;
      }
      current = current.getCause();
    }
    return false;
  }

  private int validateAlertThreshold(Integer alertThreshold) {
    if (alertThreshold == null) {
      return DEFAULT_ALERT_THRESHOLD;
    }
    if (alertThreshold < 1 || alertThreshold > 100) {
      throw new BaseAppException(BudgetErrorCode.BUDGET_THRESHOLD_INVALID);
    }
    return alertThreshold;
  }

  private CategorySpendingTrendResponse buildCategoryTrend(
      UUID userId, Category category, int targetMonth, int targetYear) {
    YearMonth endYm = YearMonth.of(targetYear, targetMonth);
    YearMonth startYm = endYm.minusMonths(TREND_MONTH_COUNT - 1L);
    InstantRange span = PeriodUtils.monthSpanRange(startYm, endYm);
    UUID categoryId = category != null ? category.getId() : null;

    Map<YearMonth, BigDecimal> bucketMap = new HashMap<>();
    List<MonthlyExpenseProjection> buckets =
        transactionRepository.findMonthlyExpenseBuckets(
            userId, span.start(), span.end(), categoryId);
    for (MonthlyExpenseProjection bucket : buckets) {
      bucketMap.put(
          YearMonth.of(bucket.getYear(), bucket.getMonth()),
          MoneyUtils.scale(bucket.getTotalAmount()));
    }

    List<TrendPointDto> points = new ArrayList<>(TREND_MONTH_COUNT);
    BigDecimal priorActiveSum = MoneyUtils.ZERO;
    int priorActiveCount = 0;

    for (int i = 0; i < TREND_MONTH_COUNT; i++) {
      YearMonth ym = startYm.plusMonths(i);
      BigDecimal amount = bucketMap.getOrDefault(ym, MoneyUtils.ZERO);
      points.add(
          new TrendPointDto(ym.getYear(), ym.getMonthValue(), "Th " + ym.getMonthValue(), amount));

      // Exclude target month M (index 5); only average prior 5 months (M-5..M-1) with spending > 0
      if (i < TREND_MONTH_COUNT - 1 && amount.compareTo(BigDecimal.ZERO) > 0) {
        priorActiveSum = priorActiveSum.add(amount);
        priorActiveCount++;
      }
    }

    BigDecimal averageFivePrevious =
        priorActiveCount > 0
            ? priorActiveSum.divide(BigDecimal.valueOf(priorActiveCount), 2, RoundingMode.HALF_UP)
            : MoneyUtils.ZERO;

    String categoryName = category != null ? category.getName() : "Tổng chi tiêu";
    return new CategorySpendingTrendResponse(
        categoryId, categoryName, averageFivePrevious, List.copyOf(points));
  }

  private Comparator<BudgetSummaryResponse> budgetComparator(BudgetSortBy sortBy) {
    Comparator<BudgetSummaryResponse> byName = BudgetSummaryResponse.byCategoryName();
    return switch (sortBy) {
      case NAME_ASC -> byName;
      case USED_PERCENT_DESC ->
          Comparator.comparing(BudgetSummaryResponse::usedPercent, Comparator.reverseOrder())
              .thenComparing(BudgetSummaryResponse::remainingAmount)
              .thenComparing(byName);
      case REMAINING_ASC ->
          Comparator.comparing(BudgetSummaryResponse::remainingAmount)
              .thenComparing(BudgetSummaryResponse::usedPercent, Comparator.reverseOrder())
              .thenComparing(byName);
    };
  }

  private List<DailyTransactionGroupResponse> groupTransactionsByDate(
      List<Transaction> transactions) {
    Map<LocalDate, List<Transaction>> grouped = new LinkedHashMap<>();
    for (Transaction tx : transactions) {
      LocalDate date = tx.getTransactionDate().atZone(PeriodUtils.BUSINESS_ZONE).toLocalDate();
      grouped.computeIfAbsent(date, k -> new ArrayList<>()).add(tx);
    }

    List<DailyTransactionGroupResponse> groups = new ArrayList<>(grouped.size());
    for (Map.Entry<LocalDate, List<Transaction>> entry : grouped.entrySet()) {
      BigDecimal dailyExpense = MoneyUtils.ZERO;
      List<TransactionResponse> items = new ArrayList<>(entry.getValue().size());
      for (Transaction tx : entry.getValue()) {
        dailyExpense = dailyExpense.add(tx.getAmount());
        items.add(TransactionResponse.from(tx));
      }
      groups.add(
          new DailyTransactionGroupResponse(
              entry.getKey(), dailyExpense, MoneyUtils.ZERO, List.copyOf(items)));
    }
    return List.copyOf(groups);
  }
}
