package com.ninepaws.backend.dtos.dashboard;

import com.ninepaws.backend.enums.PeriodType;
import java.util.List;

public record DashboardResponse(
    PeriodType periodType,
    Integer month,
    int year,
    DashboardSummaryDto summary,
    int categoryCount,
    List<CategoryBreakdownItem> categoryBreakdown,
    SpendingTrendDto trend,
    DashboardBudgetSummaryDto budgetSummary) {}
