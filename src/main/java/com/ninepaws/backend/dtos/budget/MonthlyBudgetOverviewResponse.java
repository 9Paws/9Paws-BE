package com.ninepaws.backend.dtos.budget;

import java.util.List;

public record MonthlyBudgetOverviewResponse(
    int month,
    int year,
    int daysRemainingInMonth,
    BudgetSummaryResponse totalBudget,
    int categoryBudgetCount,
    List<BudgetSummaryResponse> categoryBudgets) {}
