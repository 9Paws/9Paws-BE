package com.ninepaws.backend.services.impl;

import com.ninepaws.backend.dtos.budget.MonthlyBudgetOverviewResponse;
import com.ninepaws.backend.dtos.dashboard.DashboardResponse;
import com.ninepaws.backend.dtos.recurring.RecurringTransactionResponse;
import com.ninepaws.backend.dtos.splitbill.SplitBillSummaryResponse;
import com.ninepaws.backend.dtos.transaction.DailyTransactionGroupResponse;
import com.ninepaws.backend.dtos.transaction.MonthlyTransactionHistoryResponse;
import com.ninepaws.backend.dtos.transaction.TransactionResponse;
import com.ninepaws.backend.dtos.wallet.WalletListResponse;
import com.ninepaws.backend.enums.BudgetSortBy;
import com.ninepaws.backend.enums.PeriodType;
import com.ninepaws.backend.enums.SplitBillStatus;
import com.ninepaws.backend.enums.TransactionType;
import com.ninepaws.backend.services.BudgetService;
import com.ninepaws.backend.services.DashboardService;
import com.ninepaws.backend.services.RecurringTransactionService;
import com.ninepaws.backend.services.SplitBillService;
import com.ninepaws.backend.services.TransactionService;
import com.ninepaws.backend.services.WalletService;
import com.ninepaws.backend.utils.PeriodUtils;
import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class MiuMiuAdvisorTools {

  private static final int MAX_RETURNED_TRANSACTIONS = 20;
  private static final int MAX_RETURNED_SPLIT_BILLS = 20;

  private final DashboardService dashboardService;
  private final BudgetService budgetService;
  private final WalletService walletService;
  private final TransactionService transactionService;
  private final RecurringTransactionService recurringTransactionService;
  private final SplitBillService splitBillService;

  public record RecentTransactionsToolResult(
      int month,
      int year,
      int totalCount,
      BigDecimal totalExpense,
      BigDecimal totalIncome,
      boolean truncated,
      List<TransactionResponse> transactions) {}

  @Tool(
      description =
          "Lấy báo cáo tổng quan thu chi, phân bổ danh mục và xu hướng theo tháng hoặc năm cho người dùng hiện tại")
  public DashboardResponse getDashboardSummary(
      @ToolParam(required = false, description = "MONTHLY hoặc YEARLY; mặc định MONTHLY")
          String periodType,
      @ToolParam(
              required = false,
              description = "Tháng cần xem (1-12), để trống nếu xem tháng hiện tại")
          Integer month,
      @ToolParam(
              required = false,
              description = "Năm cần xem (VD: 2026), để trống nếu xem năm hiện tại")
          Integer year,
      ToolContext toolContext) {
    UUID userId = MiuMiuToolContextSupport.requireUserId(toolContext);
    PeriodType resolvedPeriodType =
        parseEnumOrDefault(periodType, PeriodType.class, PeriodType.MONTHLY);
    return dashboardService.getDashboard(
        userId, resolvedPeriodType, normalizeMonth(month), normalizeYear(year));
  }

  @Tool(
      description =
          "Lấy tổng quan ngân sách tháng (tổng ngân sách, ngân sách từng danh mục, đã tiêu, còn lại và số ngày còn lại trong tháng)")
  public MonthlyBudgetOverviewResponse getMonthlyBudgetOverview(
      @ToolParam(required = false, description = "Tháng cần xem (1-12)") Integer month,
      @ToolParam(required = false, description = "Năm cần xem") Integer year,
      ToolContext toolContext) {
    UUID userId = MiuMiuToolContextSupport.requireUserId(toolContext);
    return budgetService.getMonthlyOverview(
        userId, normalizeMonth(month), normalizeYear(year), BudgetSortBy.USED_PERCENT_DESC);
  }

  @Tool(
      description =
          "Lấy danh sách các ví thanh toán đang hoạt động, heo đất tích lũy và tổng số dư hiện tại của người dùng")
  public WalletListResponse getUserWalletsSummary(ToolContext toolContext) {
    UUID userId = MiuMiuToolContextSupport.requireUserId(toolContext);
    return walletService.getWallets(userId, null);
  }

  @Tool(
      description =
          "Tìm kiếm giao dịch thu chi gần đây của người dùng theo tháng, năm, loại (EXPENSE/INCOME), danh mục, ví hoặc từ khóa; trả tối đa 20 giao dịch")
  public RecentTransactionsToolResult searchRecentTransactions(
      @ToolParam(required = false, description = "Tháng (1-12)") Integer month,
      @ToolParam(required = false, description = "Năm") Integer year,
      @ToolParam(required = false, description = "Loại giao dịch: EXPENSE hoặc INCOME") String type,
      @ToolParam(required = false, description = "UUID danh mục") UUID categoryId,
      @ToolParam(required = false, description = "UUID ví") UUID walletId,
      @ToolParam(required = false, description = "Từ khóa ghi chú hoặc địa điểm") String keyword,
      ToolContext toolContext) {
    UUID userId = MiuMiuToolContextSupport.requireUserId(toolContext);
    TransactionType resolvedType = parseEnumOrDefault(type, TransactionType.class, null);
    MonthlyTransactionHistoryResponse history =
        transactionService.getMonthlyHistory(
            userId,
            normalizeMonth(month),
            normalizeYear(year),
            resolvedType,
            categoryId,
            walletId,
            keyword);
    List<DailyTransactionGroupResponse> groups =
        history.dailyGroups() != null ? history.dailyGroups() : List.of();
    List<TransactionResponse> flattened =
        groups.stream()
            .filter(group -> group.transactions() != null)
            .flatMap(group -> group.transactions().stream())
            .toList();
    boolean truncated = flattened.size() > MAX_RETURNED_TRANSACTIONS;
    List<TransactionResponse> capped =
        truncated ? flattened.subList(0, MAX_RETURNED_TRANSACTIONS) : flattened;
    return new RecentTransactionsToolResult(
        history.month(),
        history.year(),
        history.totalCount(),
        history.totalExpense(),
        history.totalIncome(),
        truncated,
        capped);
  }

  @Tool(
      description =
          "Lấy danh sách các khoản thu/chi định kỳ đang hoạt động và ngày đến hạn tiếp theo")
  public List<RecurringTransactionResponse> getUpcomingRecurringTransactions(
      ToolContext toolContext) {
    UUID userId = MiuMiuToolContextSupport.requireUserId(toolContext);
    return recurringTransactionService.getRecurringTransactions(userId, true);
  }

  @Tool(description = "Lấy danh sách các hóa đơn chia tiền nhóm đang thu tiền (COLLECTING)")
  public List<SplitBillSummaryResponse> getCollectingSplitBills(ToolContext toolContext) {
    UUID userId = MiuMiuToolContextSupport.requireUserId(toolContext);
    return splitBillService
        .getSplitBills(userId, SplitBillStatus.COLLECTING, null, 0, MAX_RETURNED_SPLIT_BILLS)
        .getContent();
  }

  private Integer normalizeMonth(Integer month) {
    return (month != null && month >= 1 && month <= 12) ? month : null;
  }

  private Integer normalizeYear(Integer year) {
    return (year != null && year >= PeriodUtils.MIN_YEAR && year <= PeriodUtils.MAX_YEAR)
        ? year
        : null;
  }

  private <E extends Enum<E>> E parseEnumOrDefault(String raw, Class<E> enumType, E defaultValue) {
    if (raw == null || raw.isBlank()) {
      return defaultValue;
    }
    try {
      return Enum.valueOf(enumType, raw.trim().toUpperCase(Locale.ROOT));
    } catch (IllegalArgumentException ex) {
      return defaultValue;
    }
  }
}
