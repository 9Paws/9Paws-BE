package com.ninepaws.backend.controllers;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ninepaws.backend.dtos.budget.BudgetDetailResponse;
import com.ninepaws.backend.dtos.budget.BudgetSummaryResponse;
import com.ninepaws.backend.dtos.budget.CategorySpendingTrendResponse;
import com.ninepaws.backend.dtos.budget.MonthlyBudgetOverviewResponse;
import com.ninepaws.backend.dtos.dashboard.TrendPointDto;
import com.ninepaws.backend.dtos.transaction.TransactionCategorySummary;
import com.ninepaws.backend.enums.BudgetSortBy;
import com.ninepaws.backend.enums.BudgetStatus;
import com.ninepaws.backend.enums.BudgetTransactionFilter;
import com.ninepaws.backend.enums.TransactionType;
import com.ninepaws.backend.exceptions.BaseAppException;
import com.ninepaws.backend.exceptions.GlobalExceptionHandler;
import com.ninepaws.backend.exceptions.error.BudgetErrorCode;
import com.ninepaws.backend.security.UserPrincipal;
import com.ninepaws.backend.services.BudgetService;
import java.math.BigDecimal;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

@ExtendWith(MockitoExtension.class)
class BudgetControllerTest {

  @Mock private BudgetService budgetService;

  @InjectMocks private BudgetController budgetController;

  private MockMvc mockMvc;
  private UUID userId;

  @BeforeEach
  void setUp() {
    mockMvc =
        MockMvcBuilders.standaloneSetup(budgetController)
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();
    userId = UUID.randomUUID();
    UserPrincipal principal =
        new UserPrincipal(userId, "mai@test.com", "pass", true, Collections.emptyList());
    SecurityContextHolder.getContext()
        .setAuthentication(
            new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities()));
  }

  @AfterEach
  void tearDown() {
    SecurityContextHolder.clearContext();
  }

  @Test
  @DisplayName("GET /api/v1/budgets returns monthly overview")
  void shouldReturnMonthlyOverview() throws Exception {
    BudgetSummaryResponse summary = sampleBudgetSummary(UUID.randomUUID());
    MonthlyBudgetOverviewResponse overview =
        new MonthlyBudgetOverviewResponse(10, 2026, 23, null, 1, List.of(summary));
    when(budgetService.getMonthlyOverview(userId, 10, 2026, BudgetSortBy.NAME_ASC))
        .thenReturn(overview);

    mockMvc
        .perform(
            get("/api/v1/budgets")
                .param("month", "10")
                .param("year", "2026")
                .param("sortBy", "NAME_ASC"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.httpStatus").value(200))
        .andExpect(jsonPath("$.data.month").value(10))
        .andExpect(jsonPath("$.data.daysRemainingInMonth").value(23))
        .andExpect(jsonPath("$.data.categoryBudgetCount").value(1));
  }

  @Test
  @DisplayName("GET /api/v1/budgets/category-trend returns 6-month trend & 5-month active average")
  void shouldReturnCategoryTrend() throws Exception {
    UUID catId = UUID.randomUUID();
    CategorySpendingTrendResponse trend =
        new CategorySpendingTrendResponse(
            catId,
            "Ẩm thực",
            new BigDecimal("48800.00"),
            List.of(new TrendPointDto(2026, 10, "Th 10", new BigDecimal("100000.00"))));
    when(budgetService.getCategorySpendingTrend(userId, catId, 10, 2026)).thenReturn(trend);

    mockMvc
        .perform(
            get("/api/v1/budgets/category-trend")
                .param("categoryId", catId.toString())
                .param("month", "10")
                .param("year", "2026"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.httpStatus").value(200))
        .andExpect(jsonPath("$.data.averageFivePreviousMonths").value(48800.00));
  }

  @Test
  @DisplayName("GET /api/v1/budgets/{id} returns budget detail")
  void shouldReturnBudgetDetail() throws Exception {
    UUID budgetId = UUID.randomUUID();
    BudgetSummaryResponse summary = sampleBudgetSummary(budgetId);
    CategorySpendingTrendResponse trend =
        new CategorySpendingTrendResponse(
            summary.category().id(), "Ẩm thực", BigDecimal.ZERO, List.of());
    BudgetDetailResponse detail =
        new BudgetDetailResponse(
            summary, trend, BudgetTransactionFilter.LARGE, List.of(), List.of());
    when(budgetService.getBudgetDetail(userId, budgetId, BudgetTransactionFilter.LARGE))
        .thenReturn(detail);

    mockMvc
        .perform(get("/api/v1/budgets/{id}", budgetId).param("filter", "LARGE"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.httpStatus").value(200))
        .andExpect(jsonPath("$.data.filter").value("LARGE"));
  }

  @Test
  @DisplayName("POST /api/v1/budgets returns 201 Created and maps @Valid + business errors")
  void shouldCreateBudgetAndHandleErrors() throws Exception {
    UUID catId = UUID.randomUUID();
    UUID budgetId = UUID.randomUUID();
    when(budgetService.createBudget(eq(userId), any())).thenReturn(sampleBudgetSummary(budgetId));

    String validBody =
        """
        {
          "categoryId": "%s",
          "month": 10,
          "year": 2026,
          "amountLimit": 1000000.00,
          "alertThreshold": 80
        }
        """
            .formatted(catId);

    mockMvc
        .perform(post("/api/v1/budgets").contentType(MediaType.APPLICATION_JSON).content(validBody))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.httpStatus").value(201))
        .andExpect(jsonPath("$.data.id").value(budgetId.toString()));

    // Invalid amount <= 0 -> 400
    mockMvc
        .perform(
            post("/api/v1/budgets")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {
                      "month": 10,
                      "year": 2026,
                      "amountLimit": 0,
                      "alertThreshold": 80
                    }
                    """))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.httpStatus").value(400));

    // >2 decimal places -> 400
    mockMvc
        .perform(
            post("/api/v1/budgets")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {
                      "month": 10,
                      "year": 2026,
                      "amountLimit": 100.005,
                      "alertThreshold": 80
                    }
                    """))
        .andExpect(status().isBadRequest());

    // alertThreshold 101 -> 400
    mockMvc
        .perform(
            post("/api/v1/budgets")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {
                      "month": 10,
                      "year": 2026,
                      "amountLimit": 100000.00,
                      "alertThreshold": 101
                    }
                    """))
        .andExpect(status().isBadRequest());

    // Duplicate 409 BUDGET_502
    when(budgetService.createBudget(eq(userId), any()))
        .thenThrow(new BaseAppException(BudgetErrorCode.BUDGET_ALREADY_EXISTS));
    mockMvc
        .perform(post("/api/v1/budgets").contentType(MediaType.APPLICATION_JSON).content(validBody))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.httpStatus").value(409))
        .andExpect(jsonPath("$.errorCode").value("BUDGET_502"));

    // INCOME category 400 BUDGET_503
    when(budgetService.createBudget(eq(userId), any()))
        .thenThrow(new BaseAppException(BudgetErrorCode.BUDGET_CATEGORY_MUST_BE_EXPENSE));
    mockMvc
        .perform(post("/api/v1/budgets").contentType(MediaType.APPLICATION_JSON).content(validBody))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.httpStatus").value(400))
        .andExpect(jsonPath("$.errorCode").value("BUDGET_503"));
  }

  @Test
  @DisplayName("PUT & DELETE /api/v1/budgets/{id} return 200 and map 404 BUDGET_501")
  void shouldUpdateAndDeleteBudget() throws Exception {
    UUID budgetId = UUID.randomUUID();
    when(budgetService.updateBudget(eq(userId), eq(budgetId), any()))
        .thenReturn(sampleBudgetSummary(budgetId));

    mockMvc
        .perform(
            put("/api/v1/budgets/{id}", budgetId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {
                      "amountLimit": 800000.00,
                      "alertThreshold": 75
                    }
                    """))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.httpStatus").value(200));

    doNothing().when(budgetService).deleteBudget(userId, budgetId);
    mockMvc
        .perform(delete("/api/v1/budgets/{id}", budgetId))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.httpStatus").value(200));

    UUID missingId = UUID.randomUUID();
    when(budgetService.getBudgetDetail(userId, missingId, BudgetTransactionFilter.ALL))
        .thenThrow(new BaseAppException(BudgetErrorCode.BUDGET_NOT_FOUND));
    mockMvc
        .perform(get("/api/v1/budgets/{id}", missingId))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.httpStatus").value(404))
        .andExpect(jsonPath("$.errorCode").value("BUDGET_501"));
  }

  @Test
  @DisplayName("Invalid enum or UUID query/path params return 400 WEB_400")
  void shouldReturn400Web400OnInvalidEnumAndUuidParams() throws Exception {
    mockMvc
        .perform(get("/api/v1/budgets").param("sortBy", "INVALID"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.httpStatus").value(400))
        .andExpect(jsonPath("$.errorCode").value("WEB_400"));

    mockMvc
        .perform(get("/api/v1/budgets/category-trend").param("categoryId", "bad-uuid"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.httpStatus").value(400))
        .andExpect(jsonPath("$.errorCode").value("WEB_400"));

    mockMvc
        .perform(get("/api/v1/budgets/{id}", "not-a-uuid"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.httpStatus").value(400))
        .andExpect(jsonPath("$.errorCode").value("WEB_400"));

    mockMvc
        .perform(get("/api/v1/budgets/{id}", UUID.randomUUID()).param("filter", "INVALID"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.httpStatus").value(400))
        .andExpect(jsonPath("$.errorCode").value("WEB_400"));
  }

  private BudgetSummaryResponse sampleBudgetSummary(UUID id) {
    return new BudgetSummaryResponse(
        id,
        10,
        2026,
        new BigDecimal("1000000.00"),
        80,
        new TransactionCategorySummary(
            UUID.randomUUID(), "Ẩm thực", TransactionType.EXPENSE, "utensils", "#FF6B35"),
        false,
        new BigDecimal("500000.00"),
        new BigDecimal("500000.00"),
        new BigDecimal("50.0"),
        BudgetStatus.SAFE);
  }
}
