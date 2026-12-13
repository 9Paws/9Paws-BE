package com.ninepaws.backend.dtos.transaction;

import java.math.BigDecimal;
import java.util.List;

public record MonthlyTransactionHistoryResponse(
    int month,
    int year,
    int totalCount,
    BigDecimal totalExpense,
    BigDecimal totalIncome,
    List<DailyTransactionGroupResponse> dailyGroups) {}
