package com.ninepaws.backend.controllers;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ninepaws.backend.dtos.dashboard.CategoryBreakdownItem;
import com.ninepaws.backend.dtos.dashboard.DashboardBudgetSummaryDto;
import com.ninepaws.backend.dtos.dashboard.DashboardResponse;
import com.ninepaws.backend.dtos.dashboard.DashboardSummaryDto;
import com.ninepaws.backend.dtos.dashboard.SpendingTrendDto;
import com.ninepaws.backend.dtos.dashboard.TrendPointDto;
import com.ninepaws.backend.enums.PeriodType;
import com.ninepaws.backend.exceptions.BaseAppException;
import com.ninepaws.backend.exceptions.GlobalExceptionHandler;
import com.ninepaws.backend.exceptions.error.TransactionErrorCode;
import com.ninepaws.backend.security.UserPrincipal;
import com.ninepaws.backend.services.DashboardService;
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
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

@ExtendWith(MockitoExtension.class)
class DashboardControllerTest {

  @Mock private DashboardService dashboardService;

  @InjectMocks private DashboardController dashboardController;

  private MockMvc mockMvc;
  private UUID userId;

  @BeforeEach
  void setUp() {
    mockMvc =
        MockMvcBuilders.standaloneSetup(dashboardController)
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
  @DisplayName("GET /api/v1/dashboard returns MONTHLY analytics payload wrapped in SingleResponse")
  void shouldReturnMonthlyDashboard() throws Exception {
    DashboardResponse response =
        new DashboardResponse(
            PeriodType.MONTHLY,
            10,
            2026,
            new DashboardSummaryDto(
                new BigDecimal("2164663.00"),
                new BigDecimal("192000.00"),
                new BigDecimal("1467500.00"),
                new BigDecimal("218000.00"),
                new BigDecimal("47.5"),
                new BigDecimal("-11.9")),
            1,
            List.of(
                new CategoryBreakdownItem(
                    UUID.randomUUID(),
                    "Ẩm thực",
                    "utensils",
                    "#FF6B35",
                    new BigDecimal("2164663.00"),
                    new BigDecimal("100.0"),
                    5L)),
            new SpendingTrendDto(
                new BigDecimal("360777.17"),
                List.of(new TrendPointDto(2026, 10, "T10", new BigDecimal("2164663.00")))),
            new DashboardBudgetSummaryDto(null, List.of()));

    when(dashboardService.getDashboard(userId, PeriodType.MONTHLY, 10, 2026)).thenReturn(response);

    mockMvc
        .perform(
            get("/api/v1/dashboard")
                .param("periodType", "MONTHLY")
                .param("month", "10")
                .param("year", "2026"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.httpStatus").value(200))
        .andExpect(jsonPath("$.data.periodType").value("MONTHLY"))
        .andExpect(jsonPath("$.data.month").value(10))
        .andExpect(jsonPath("$.data.summary.expenseChangePercent").value(47.5))
        .andExpect(jsonPath("$.data.categoryCount").value(1));
  }

  @Test
  @DisplayName("GET /api/v1/dashboard supports YEARLY mode")
  void shouldReturnYearlyDashboard() throws Exception {
    DashboardResponse response =
        new DashboardResponse(
            PeriodType.YEARLY,
            null,
            2026,
            new DashboardSummaryDto(
                new BigDecimal("12000000.00"),
                new BigDecimal("24000000.00"),
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                null,
                null),
            0,
            List.of(),
            new SpendingTrendDto(new BigDecimal("1000000.00"), List.of()),
            null);

    when(dashboardService.getDashboard(userId, PeriodType.YEARLY, null, 2026)).thenReturn(response);

    mockMvc
        .perform(get("/api/v1/dashboard").param("periodType", "YEARLY").param("year", "2026"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.httpStatus").value(200))
        .andExpect(jsonPath("$.data.periodType").value("YEARLY"))
        .andExpect(jsonPath("$.data.month").isEmpty())
        .andExpect(jsonPath("$.data.budgetSummary").isEmpty());
  }

  @Test
  @DisplayName("GET /api/v1/dashboard returns 400 TX_404 on invalid month")
  void shouldReturn400WhenMonthInvalid() throws Exception {
    when(dashboardService.getDashboard(userId, PeriodType.MONTHLY, 13, 2026))
        .thenThrow(new BaseAppException(TransactionErrorCode.INVALID_PERIOD));

    mockMvc
        .perform(get("/api/v1/dashboard").param("month", "13").param("year", "2026"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.httpStatus").value(400))
        .andExpect(jsonPath("$.errorCode").value("TX_404"));
  }

  @Test
  @DisplayName("GET /api/v1/dashboard returns 400 WEB_400 on invalid enum or integer query params")
  void shouldReturn400Web400OnInvalidQueryParamTypes() throws Exception {
    mockMvc
        .perform(get("/api/v1/dashboard").param("periodType", "WEEKLY"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.httpStatus").value(400))
        .andExpect(jsonPath("$.errorCode").value("WEB_400"));

    mockMvc
        .perform(get("/api/v1/dashboard").param("month", "abc"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.httpStatus").value(400))
        .andExpect(jsonPath("$.errorCode").value("WEB_400"));
  }
}
