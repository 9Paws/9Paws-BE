package com.ninepaws.backend.dtos.dashboard;

import java.math.BigDecimal;

public record DashboardSummaryDto(
    BigDecimal totalExpense,
    BigDecimal totalIncome,
    BigDecimal previousExpense,
    BigDecimal previousIncome,
    BigDecimal expenseChangePercent,
    BigDecimal incomeChangePercent) {}
