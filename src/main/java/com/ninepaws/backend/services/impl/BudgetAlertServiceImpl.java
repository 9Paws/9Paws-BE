package com.ninepaws.backend.services.impl;

import com.ninepaws.backend.dtos.budget.BudgetSummaryResponse;
import com.ninepaws.backend.entities.Budget;
import com.ninepaws.backend.entities.Notification;
import com.ninepaws.backend.enums.BudgetStatus;
import com.ninepaws.backend.enums.NotificationType;
import com.ninepaws.backend.events.TransactionChangedEvent;
import com.ninepaws.backend.repositories.BudgetRepository;
import com.ninepaws.backend.repositories.NotificationRepository;
import com.ninepaws.backend.repositories.TransactionRepository;
import com.ninepaws.backend.services.BudgetAlertService;
import com.ninepaws.backend.utils.MoneyUtils;
import com.ninepaws.backend.utils.PeriodUtils;
import com.ninepaws.backend.utils.PeriodUtils.InstantRange;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.YearMonth;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class BudgetAlertServiceImpl implements BudgetAlertService {

  public static final String WARNING_TITLE_PREFIX = "[Cảnh báo ngân sách] ";
  public static final String EXCEEDED_TITLE_PREFIX = "[Vượt ngân sách] ";
  private static final int MAX_TITLE_LENGTH = 200;

  private final BudgetRepository budgetRepository;
  private final TransactionRepository transactionRepository;
  private final NotificationRepository notificationRepository;

  @Override
  @Transactional
  public void evaluateBudgetsForTransactionChange(TransactionChangedEvent event) {
    if (event == null || event.userId() == null || event.affectedYearMonths().isEmpty()) {
      return;
    }

    Set<UUID> affectedIds = new HashSet<>();
    for (YearMonth ym : event.affectedYearMonths()) {
      List<UUID> ids =
          event.affectedCategoryIds().isEmpty()
              ? budgetRepository.findTotalBudgetIds(
                  event.userId(), ym.getMonthValue(), ym.getYear())
              : budgetRepository.findAffectedBudgetIds(
                  event.userId(), ym.getMonthValue(), ym.getYear(), event.affectedCategoryIds());
      affectedIds.addAll(ids);
    }

    if (affectedIds.isEmpty()) {
      return;
    }

    // Global lock hierarchy: Transaction -> Wallet(s) -> Budget(s) sorted unsigned ascending by
    // UUID
    List<UUID> orderedBudgetIds =
        affectedIds.stream().sorted(Comparator.comparing(UUID::toString)).toList();

    for (UUID budgetId : orderedBudgetIds) {
      budgetRepository.findByIdForUpdate(budgetId).ifPresent(this::evaluateLockedBudget);
    }
  }

  @Override
  @Transactional
  public BigDecimal evaluateLockedBudget(Budget budget) {
    if (budget == null || budget.getUser() == null || budget.getUser().getId() == null) {
      return MoneyUtils.ZERO;
    }

    UUID userId = budget.getUser().getId();
    UUID categoryId = budget.getCategory() != null ? budget.getCategory().getId() : null;
    InstantRange range = PeriodUtils.monthRange(budget.getYear(), budget.getMonth());

    BigDecimal spent =
        MoneyUtils.scale(
            transactionRepository.sumExpenseBetween(
                userId, range.start(), range.end(), categoryId));
    BigDecimal limit = MoneyUtils.scale(budget.getAmountLimit());
    BudgetStatus status =
        BudgetSummaryResponse.resolveStatus(spent, limit, budget.getAlertThreshold());

    if (status == BudgetStatus.SAFE) {
      return spent;
    }

    String prefix = status == BudgetStatus.EXCEEDED ? EXCEEDED_TITLE_PREFIX : WARNING_TITLE_PREFIX;

    boolean alreadySent =
        notificationRepository.existsByBudgetIdAndTypeAndTitleStartingWith(
            budget.getId(), NotificationType.BUDGET_ALERT, prefix);
    if (alreadySent) {
      return spent;
    }

    BigDecimal usedPercent =
        limit.compareTo(BigDecimal.ZERO) > 0
            ? spent.multiply(BigDecimal.valueOf(100)).divide(limit, 1, RoundingMode.HALF_UP)
            : BigDecimal.ZERO.setScale(1, RoundingMode.HALF_UP);

    String budgetLabel =
        budget.getCategory() != null ? budget.getCategory().getName() : "Tổng ngân sách tháng";
    String title = buildTitle(prefix, budget.getMonth(), budget.getYear(), budgetLabel);
    String content =
        buildContent(
            status, budgetLabel, budget.getMonth(), budget.getYear(), spent, limit, usedPercent);

    notificationRepository.save(
        Notification.builder()
            .user(budget.getUser())
            .budget(budget)
            .type(NotificationType.BUDGET_ALERT)
            .title(title)
            .content(content)
            .actionStatus(null)
            .isRead(false)
            .build());
    return spent;
  }

  private String buildTitle(String prefix, int month, int year, String budgetLabel) {
    String raw = prefix + "Tháng " + month + "/" + year + " - " + budgetLabel;
    return raw.length() > MAX_TITLE_LENGTH ? raw.substring(0, MAX_TITLE_LENGTH) : raw;
  }

  private String buildContent(
      BudgetStatus status,
      String budgetLabel,
      int month,
      int year,
      BigDecimal spent,
      BigDecimal limit,
      BigDecimal usedPercent) {
    String spentFormatted = formatVnd(spent);
    String limitFormatted = formatVnd(limit);
    if (status == BudgetStatus.EXCEEDED) {
      return String.format(
          "Miu Miu nhắc nhẹ nha: %s tháng %d/%d đã vượt hạn mức (%s / %s, đạt %s%%). Bạn nhớ cân đối lại chi tiêu nhé!",
          budgetLabel, month, year, spentFormatted, limitFormatted, usedPercent.toPlainString());
    }
    return String.format(
        "Miu Miu thấy %s tháng %d/%d đã đạt %s%% hạn mức (%s / %s). Mình cùng chú ý chi tiêu hơn nha!",
        budgetLabel, month, year, usedPercent.toPlainString(), spentFormatted, limitFormatted);
  }

  private String formatVnd(BigDecimal amount) {
    DecimalFormatSymbols symbols = DecimalFormatSymbols.getInstance(Locale.GERMAN);
    DecimalFormat df = new DecimalFormat("#,##0.##", symbols);
    return df.format(amount) + " đ";
  }
}
