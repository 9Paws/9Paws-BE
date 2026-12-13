package com.ninepaws.backend.dtos.budget;

import com.ninepaws.backend.dtos.transaction.TransactionCategorySummary;
import com.ninepaws.backend.entities.Budget;
import com.ninepaws.backend.enums.BudgetStatus;
import com.ninepaws.backend.utils.MoneyUtils;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.Collator;
import java.util.Comparator;
import java.util.Locale;
import java.util.UUID;

public record BudgetSummaryResponse(
    UUID id,
    int month,
    int year,
    BigDecimal amountLimit,
    int alertThreshold,
    TransactionCategorySummary category,
    boolean isTotalBudget,
    BigDecimal spentAmount,
    BigDecimal remainingAmount,
    BigDecimal usedPercent,
    BudgetStatus status) {

  private static final BigDecimal ONE_HUNDRED = BigDecimal.valueOf(100);

  public static BudgetSummaryResponse of(Budget budget, BigDecimal rawSpentAmount) {
    BigDecimal limit = MoneyUtils.scale(budget.getAmountLimit());
    BigDecimal spent = MoneyUtils.scale(rawSpentAmount);
    BigDecimal remaining = MoneyUtils.scale(limit.subtract(spent));
    BigDecimal usedPercent =
        limit.compareTo(BigDecimal.ZERO) > 0
            ? spent.multiply(ONE_HUNDRED).divide(limit, 1, RoundingMode.HALF_UP)
            : BigDecimal.ZERO.setScale(1, RoundingMode.HALF_UP);
    BudgetStatus status = resolveStatus(spent, limit, budget.getAlertThreshold());

    return new BudgetSummaryResponse(
        budget.getId(),
        budget.getMonth(),
        budget.getYear(),
        limit,
        budget.getAlertThreshold(),
        TransactionCategorySummary.from(budget.getCategory()),
        budget.getCategory() == null,
        spent,
        remaining,
        usedPercent,
        status);
  }

  /**
   * Computes budget status using exact cross-multiplication rather than rounded 1-decimal
   * percentage so borderline fractional expenses never trigger false-positive warnings.
   */
  public static BudgetStatus resolveStatus(
      BigDecimal spentAmount, BigDecimal amountLimit, int alertThreshold) {
    BigDecimal spent = MoneyUtils.scale(spentAmount);
    BigDecimal limit = MoneyUtils.scale(amountLimit);
    if (limit.compareTo(BigDecimal.ZERO) <= 0) {
      return BudgetStatus.SAFE;
    }
    if (spent.compareTo(limit) >= 0) {
      return BudgetStatus.EXCEEDED;
    }
    BigDecimal thresholdNumerator = limit.multiply(BigDecimal.valueOf(alertThreshold));
    if (spent.multiply(ONE_HUNDRED).compareTo(thresholdNumerator) >= 0) {
      return BudgetStatus.WARNING;
    }
    return BudgetStatus.SAFE;
  }

  public static Comparator<BudgetSummaryResponse> byCategoryName() {
    Collator collator = Collator.getInstance(Locale.of("vi", "VN"));
    collator.setStrength(Collator.SECONDARY);
    return Comparator.comparing(b -> b.category() != null ? b.category().name() : "", collator);
  }
}
