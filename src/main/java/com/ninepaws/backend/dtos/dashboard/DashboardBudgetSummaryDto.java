package com.ninepaws.backend.dtos.dashboard;

import com.ninepaws.backend.dtos.budget.BudgetSummaryResponse;
import java.util.List;

public record DashboardBudgetSummaryDto(
    BudgetSummaryResponse totalBudget, List<BudgetSummaryResponse> topCategoryBudgets) {}
