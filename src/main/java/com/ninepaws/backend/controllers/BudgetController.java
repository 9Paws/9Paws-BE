package com.ninepaws.backend.controllers;

import com.ninepaws.backend.dtos.budget.BudgetDetailResponse;
import com.ninepaws.backend.dtos.budget.BudgetSummaryResponse;
import com.ninepaws.backend.dtos.budget.CategorySpendingTrendResponse;
import com.ninepaws.backend.dtos.budget.CreateBudgetRequest;
import com.ninepaws.backend.dtos.budget.MonthlyBudgetOverviewResponse;
import com.ninepaws.backend.dtos.budget.UpdateBudgetRequest;
import com.ninepaws.backend.dtos.response.base.SingleResponse;
import com.ninepaws.backend.dtos.response.base.SuccessResponse;
import com.ninepaws.backend.enums.BudgetSortBy;
import com.ninepaws.backend.enums.BudgetTransactionFilter;
import com.ninepaws.backend.security.SecurityUtils;
import com.ninepaws.backend.services.BudgetService;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/budgets")
@RequiredArgsConstructor
public class BudgetController extends AbstractBaseController {

  private final BudgetService budgetService;

  @GetMapping
  public ResponseEntity<SingleResponse<MonthlyBudgetOverviewResponse>> getMonthlyOverview(
      @RequestParam(required = false) Integer month,
      @RequestParam(required = false) Integer year,
      @RequestParam(required = false, defaultValue = "NAME_ASC") BudgetSortBy sortBy) {
    UUID currentUserId = SecurityUtils.getCurrentUserId();
    return success(
        budgetService.getMonthlyOverview(currentUserId, month, year, sortBy),
        "Lấy danh sách ngân sách tháng thành công");
  }

  @GetMapping("/category-trend")
  public ResponseEntity<SingleResponse<CategorySpendingTrendResponse>> getCategorySpendingTrend(
      @RequestParam(required = false) UUID categoryId,
      @RequestParam(required = false) Integer month,
      @RequestParam(required = false) Integer year) {
    UUID currentUserId = SecurityUtils.getCurrentUserId();
    return success(
        budgetService.getCategorySpendingTrend(currentUserId, categoryId, month, year),
        "Lấy xu hướng chi tiêu 6 tháng thành công");
  }

  @GetMapping("/{id}")
  public ResponseEntity<SingleResponse<BudgetDetailResponse>> getBudgetDetail(
      @PathVariable UUID id,
      @RequestParam(required = false, defaultValue = "ALL") BudgetTransactionFilter filter) {
    UUID currentUserId = SecurityUtils.getCurrentUserId();
    return success(
        budgetService.getBudgetDetail(currentUserId, id, filter),
        "Lấy chi tiết ngân sách thành công");
  }

  @PostMapping
  public ResponseEntity<SingleResponse<BudgetSummaryResponse>> createBudget(
      @Valid @RequestBody CreateBudgetRequest request) {
    UUID currentUserId = SecurityUtils.getCurrentUserId();
    return created(
        budgetService.createBudget(currentUserId, request), "Tạo ngân sách mới thành công");
  }

  @PutMapping("/{id}")
  public ResponseEntity<SingleResponse<BudgetSummaryResponse>> updateBudget(
      @PathVariable UUID id, @Valid @RequestBody UpdateBudgetRequest request) {
    UUID currentUserId = SecurityUtils.getCurrentUserId();
    return success(
        budgetService.updateBudget(currentUserId, id, request), "Cập nhật ngân sách thành công");
  }

  @DeleteMapping("/{id}")
  public ResponseEntity<SuccessResponse> deleteBudget(@PathVariable UUID id) {
    UUID currentUserId = SecurityUtils.getCurrentUserId();
    budgetService.deleteBudget(currentUserId, id);
    return success("Xóa ngân sách thành công");
  }
}
