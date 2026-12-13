package com.ninepaws.backend.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ninepaws.backend.dtos.budget.MonthlyBudgetOverviewResponse;
import com.ninepaws.backend.dtos.dashboard.DashboardResponse;
import com.ninepaws.backend.dtos.recurring.RecurringTransactionResponse;
import com.ninepaws.backend.dtos.splitbill.SplitBillSummaryResponse;
import com.ninepaws.backend.dtos.transaction.DailyTransactionGroupResponse;
import com.ninepaws.backend.dtos.transaction.MonthlyTransactionHistoryResponse;
import com.ninepaws.backend.dtos.transaction.TransactionResponse;
import com.ninepaws.backend.dtos.wallet.WalletListResponse;
import com.ninepaws.backend.entities.Category;
import com.ninepaws.backend.entities.Provider;
import com.ninepaws.backend.entities.Wallet;
import com.ninepaws.backend.enums.BudgetSortBy;
import com.ninepaws.backend.enums.PeriodType;
import com.ninepaws.backend.enums.ProviderType;
import com.ninepaws.backend.enums.SplitBillStatus;
import com.ninepaws.backend.enums.TransactionType;
import com.ninepaws.backend.enums.WalletType;
import com.ninepaws.backend.repositories.CategoryRepository;
import com.ninepaws.backend.repositories.WalletRepository;
import com.ninepaws.backend.services.impl.MiuMiuAdvisorTools;
import com.ninepaws.backend.services.impl.MiuMiuTransactionTools;
import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.data.domain.PageImpl;

@ExtendWith(MockitoExtension.class)
class MiuMiuToolsTest {

  @Mock private DashboardService dashboardService;
  @Mock private BudgetService budgetService;
  @Mock private WalletService walletService;
  @Mock private TransactionService transactionService;
  @Mock private RecurringTransactionService recurringTransactionService;
  @Mock private SplitBillService splitBillService;
  @Mock private WalletRepository walletRepository;
  @Mock private CategoryRepository categoryRepository;

  private MiuMiuAdvisorTools advisorTools;
  private MiuMiuTransactionTools transactionTools;
  private UUID userId;
  private ToolContext toolContext;

  @BeforeEach
  void setUp() {
    advisorTools =
        new MiuMiuAdvisorTools(
            dashboardService,
            budgetService,
            walletService,
            transactionService,
            recurringTransactionService,
            splitBillService);
    transactionTools = new MiuMiuTransactionTools(walletRepository, categoryRepository);
    userId = UUID.randomUUID();
    toolContext = new ToolContext(Map.of("userId", userId));
  }

  @Test
  @DisplayName("No @Tool method exposes userId as a parameter or @ToolParam")
  void shouldNeverExposeUserIdAsToolParameter() {
    List<Class<?>> toolClasses = List.of(MiuMiuAdvisorTools.class, MiuMiuTransactionTools.class);
    int toolCount = 0;

    for (Class<?> clazz : toolClasses) {
      for (Method method : clazz.getDeclaredMethods()) {
        if (!method.isAnnotationPresent(Tool.class)) {
          continue;
        }
        toolCount++;
        boolean hasToolContext = false;
        for (Parameter parameter : method.getParameters()) {
          if (parameter.getType().equals(ToolContext.class)) {
            hasToolContext = true;
            continue;
          }
          assertThat(parameter.getName().toLowerCase()).doesNotContain("userid");
          ToolParam paramAnnotation = parameter.getAnnotation(ToolParam.class);
          if (paramAnnotation != null) {
            assertThat(paramAnnotation.description().toLowerCase()).doesNotContain("userid");
          }
        }
        assertThat(hasToolContext).isTrue();
      }
    }

    assertThat(toolCount).isEqualTo(8);
  }

  @Test
  @DisplayName("Missing or invalid ToolContext fails safely without delegating")
  void shouldRejectMissingOrInvalidToolContext() {
    assertThatThrownBy(() -> advisorTools.getUserWalletsSummary(null))
        .isInstanceOf(IllegalStateException.class);
    assertThatThrownBy(() -> advisorTools.getUserWalletsSummary(new ToolContext(Map.of())))
        .isInstanceOf(IllegalStateException.class);
    assertThatThrownBy(
            () ->
                transactionTools.getUserActiveWallets(new ToolContext(Map.of("userId", "invalid"))))
        .isInstanceOf(IllegalStateException.class);
  }

  @Test
  @DisplayName(
      "All 6 Advisor tools delegate with ToolContext userId, fallback enums cleanly, and cap at 20 tx")
  void shouldExecuteAllSixAdvisorToolsCorrectly() {
    DashboardResponse dashboardRes = mock(DashboardResponse.class);
    when(dashboardService.getDashboard(userId, PeriodType.MONTHLY, 10, 2026))
        .thenReturn(dashboardRes);
    assertThat(advisorTools.getDashboardSummary("INVALID_PERIOD", 10, 2026, toolContext))
        .isSameAs(dashboardRes);

    when(dashboardService.getDashboard(userId, PeriodType.YEARLY, null, 2026))
        .thenReturn(dashboardRes);
    assertThat(advisorTools.getDashboardSummary("yearly", null, 2026, toolContext))
        .isSameAs(dashboardRes);

    // Out-of-range month/year normalize cleanly to null instead of failing tool execution
    when(dashboardService.getDashboard(userId, PeriodType.MONTHLY, null, null))
        .thenReturn(dashboardRes);
    assertThat(advisorTools.getDashboardSummary(null, 13, 1800, toolContext))
        .isSameAs(dashboardRes);

    MonthlyBudgetOverviewResponse budgetRes = mock(MonthlyBudgetOverviewResponse.class);
    when(budgetService.getMonthlyOverview(userId, 10, 2026, BudgetSortBy.USED_PERCENT_DESC))
        .thenReturn(budgetRes);
    assertThat(advisorTools.getMonthlyBudgetOverview(10, 2026, toolContext)).isSameAs(budgetRes);

    when(budgetService.getMonthlyOverview(userId, null, null, BudgetSortBy.USED_PERCENT_DESC))
        .thenReturn(budgetRes);
    assertThat(advisorTools.getMonthlyBudgetOverview(0, 2500, toolContext)).isSameAs(budgetRes);

    WalletListResponse walletsRes = mock(WalletListResponse.class);
    when(walletService.getWallets(userId, null)).thenReturn(walletsRes);
    assertThat(advisorTools.getUserWalletsSummary(toolContext)).isSameAs(walletsRes);

    List<TransactionResponse> twentyFiveTx =
        Collections.nCopies(25, mock(TransactionResponse.class));
    MonthlyTransactionHistoryResponse historyRes =
        new MonthlyTransactionHistoryResponse(
            10,
            2026,
            25,
            new BigDecimal("500000.00"),
            BigDecimal.ZERO,
            List.of(
                new DailyTransactionGroupResponse(
                    LocalDate.of(2026, 10, 5),
                    new BigDecimal("500000.00"),
                    BigDecimal.ZERO,
                    twentyFiveTx)));
    when(transactionService.getMonthlyHistory(userId, 10, 2026, null, null, null, "bun"))
        .thenReturn(historyRes);

    MiuMiuAdvisorTools.RecentTransactionsToolResult recentResult =
        advisorTools.searchRecentTransactions(10, 2026, "BOGUS", null, null, "bun", toolContext);
    assertThat(recentResult.totalCount()).isEqualTo(25);
    assertThat(recentResult.truncated()).isTrue();
    assertThat(recentResult.transactions()).hasSize(20);

    RecurringTransactionResponse recurringItem = mock(RecurringTransactionResponse.class);
    when(recurringTransactionService.getRecurringTransactions(userId, true))
        .thenReturn(List.of(recurringItem));
    assertThat(advisorTools.getUpcomingRecurringTransactions(toolContext))
        .containsExactly(recurringItem);

    SplitBillSummaryResponse billSummary = mock(SplitBillSummaryResponse.class);
    when(splitBillService.getSplitBills(userId, SplitBillStatus.COLLECTING, null, 0, 20))
        .thenReturn(new PageImpl<>(List.of(billSummary)));
    assertThat(advisorTools.getCollectingSplitBills(toolContext)).containsExactly(billSummary);

    verify(transactionService)
        .getMonthlyHistory(eq(userId), eq(10), eq(2026), any(), any(), any(), eq("bun"));
  }

  @Test
  @DisplayName("Both Transaction tools map active wallets and categories from ToolContext userId")
  void shouldExecuteBothTransactionToolsCorrectly() {
    UUID walletId = UUID.randomUUID();
    Provider vcb =
        Provider.builder()
            .id(UUID.randomUUID())
            .code("VCB")
            .shortName("Vietcombank")
            .fullName("Vietcombank")
            .type(ProviderType.BANK)
            .build();
    Wallet bankWallet =
        Wallet.builder()
            .id(walletId)
            .name("Thẻ VCB")
            .type(WalletType.BANK)
            .provider(vcb)
            .isDefault(true)
            .balance(new BigDecimal("8420000.00"))
            .isArchived(false)
            .build();
    Wallet cashWallet =
        Wallet.builder()
            .id(UUID.randomUUID())
            .name("Tiền mặt")
            .type(WalletType.CASH)
            .provider(null)
            .isDefault(false)
            .balance(new BigDecimal("500000.00"))
            .isArchived(false)
            .build();

    when(walletRepository.findAllActiveByUserIdWithProvider(userId, null))
        .thenReturn(List.of(bankWallet, cashWallet));

    List<MiuMiuTransactionTools.ActiveWalletOption> walletOptions =
        transactionTools.getUserActiveWallets(toolContext);
    assertThat(walletOptions).hasSize(2);
    assertThat(walletOptions.get(0).walletId()).isEqualTo(walletId);
    assertThat(walletOptions.get(0).providerCode()).isEqualTo("VCB");
    assertThat(walletOptions.get(0).providerShortName()).isEqualTo("Vietcombank");
    assertThat(walletOptions.get(0).isDefault()).isTrue();
    assertThat(walletOptions.get(1).providerCode()).isNull();

    UUID catId = UUID.randomUUID();
    Category food =
        Category.builder()
            .id(catId)
            .name("Ẩm thực")
            .type(TransactionType.EXPENSE)
            .groupName("Chi phí sinh hoạt")
            .build();
    when(categoryRepository.searchAvailableForUser(userId, null, null, null))
        .thenReturn(List.of(food));

    List<MiuMiuTransactionTools.AvailableCategoryOption> categoryOptions =
        transactionTools.getUserCategories(toolContext);
    assertThat(categoryOptions).hasSize(1);
    assertThat(categoryOptions.get(0).categoryId()).isEqualTo(catId);
    assertThat(categoryOptions.get(0).name()).isEqualTo("Ẩm thực");
    assertThat(categoryOptions.get(0).type()).isEqualTo(TransactionType.EXPENSE);
    assertThat(categoryOptions.get(0).groupName()).isEqualTo("Chi phí sinh hoạt");
  }
}
