package com.ninepaws.backend.services;

import com.ninepaws.backend.dtos.budget.BudgetDetailResponse;
import com.ninepaws.backend.dtos.budget.BudgetSummaryResponse;
import com.ninepaws.backend.dtos.budget.CategorySpendingTrendResponse;
import com.ninepaws.backend.dtos.budget.CreateBudgetRequest;
import com.ninepaws.backend.dtos.budget.MonthlyBudgetOverviewResponse;
import com.ninepaws.backend.dtos.budget.UpdateBudgetRequest;
import com.ninepaws.backend.enums.BudgetSortBy;
import com.ninepaws.backend.enums.BudgetTransactionFilter;
import java.util.UUID;

public interface BudgetService {

  MonthlyBudgetOverviewResponse getMonthlyOverview(
      UUID userId, Integer month, Integer year, BudgetSortBy sortBy);

  CategorySpendingTrendResponse getCategorySpendingTrend(
      UUID userId, UUID categoryId, Integer month, Integer year);

  BudgetDetailResponse getBudgetDetail(UUID userId, UUID budgetId, BudgetTransactionFilter filter);

  BudgetSummaryResponse createBudget(UUID userId, CreateBudgetRequest request);

  BudgetSummaryResponse updateBudget(UUID userId, UUID budgetId, UpdateBudgetRequest request);

  void deleteBudget(UUID userId, UUID budgetId);
}
