package com.ninepaws.backend.dtos.budget;

import com.ninepaws.backend.dtos.transaction.DailyTransactionGroupResponse;
import com.ninepaws.backend.dtos.transaction.TransactionResponse;
import com.ninepaws.backend.enums.BudgetTransactionFilter;
import java.util.List;

public record BudgetDetailResponse(
    BudgetSummaryResponse budget,
    CategorySpendingTrendResponse sixMonthTrend,
    BudgetTransactionFilter filter,
    List<DailyTransactionGroupResponse> dailyGroups,
    List<TransactionResponse> largeTransactions) {}
