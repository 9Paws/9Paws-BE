package com.ninepaws.backend.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.ninepaws.backend.entities.User;
import com.ninepaws.backend.enums.AuthProvider;
import com.ninepaws.backend.enums.NotificationType;
import com.ninepaws.backend.enums.TransactionType;
import com.ninepaws.backend.repositories.CategoryRepository;
import com.ninepaws.backend.repositories.UserRepository;
import com.ninepaws.backend.security.JwtService;
import com.ninepaws.backend.services.impl.BudgetAlertServiceImpl;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@SpringBootTest(properties = "management.health.mail.enabled=false")
@AutoConfigureMockMvc
@DisplayName("Wave 2: Dashboard Analytics, Monthly Budgets & Anti-Spam BUDGET_ALERT HTTP E2E Tests")
class Wave2DashboardBudgetHttpIntegrationTest {

  private static final String USER_A_EMAIL = "wave2.http.a@ninepaws.com";
  private static final String USER_B_EMAIL = "wave2.http.b@ninepaws.com";

  @Autowired private MockMvc mockMvc;
  @Autowired private UserRepository userRepository;
  @Autowired private CategoryRepository categoryRepository;
  @Autowired private JdbcTemplate jdbcTemplate;
  @Autowired private JwtService jwtService;

  private final ObjectMapper objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());
  private User userA;
  private User userB;
  private String tokenA;
  private String tokenB;

  @BeforeEach
  void setUp() {
    cleanUsers();
    userA =
        userRepository.saveAndFlush(
            User.builder()
                .fullName("Wave 2 User A")
                .email(USER_A_EMAIL)
                .authProvider(AuthProvider.LOCAL)
                .emailVerified(true)
                .build());
    userB =
        userRepository.saveAndFlush(
            User.builder()
                .fullName("Wave 2 User B")
                .email(USER_B_EMAIL)
                .authProvider(AuthProvider.LOCAL)
                .emailVerified(true)
                .build());

    tokenA =
        "Bearer "
            + jwtService.generateAccessToken(
                userA.getId(), userA.getEmail(), UUID.randomUUID().toString());
    tokenB =
        "Bearer "
            + jwtService.generateAccessToken(
                userB.getId(), userB.getEmail(), UUID.randomUUID().toString());
  }

  @AfterEach
  void tearDown() {
    cleanUsers();
  }

  private void cleanUsers() {
    userRepository.findByEmail(USER_A_EMAIL).ifPresent(userRepository::delete);
    userRepository.findByEmail(USER_B_EMAIL).ifPresent(userRepository::delete);
  }

  @Test
  @DisplayName(
      "Full Wave 2 HTTP E2E: Archived Wallets, UTC+7 Boundary, Dashboard MONTHLY/YEARLY, Anti-Spam Alerts, Trend Average, LARGE Filter & Hard Delete")
  void shouldExecuteFullWave2DashboardAndBudgetE2EFlow() throws Exception {
    // 0. Unauthenticated blocked
    mockMvc.perform(get("/api/v1/dashboard")).andExpect(status().isUnauthorized());
    mockMvc.perform(get("/api/v1/budgets")).andExpect(status().isUnauthorized());

    // 1. Lookup categories
    var expenses =
        categoryRepository.findAllAvailableForUserAndType(userA.getId(), TransactionType.EXPENSE);
    var incomes =
        categoryRepository.findAllAvailableForUserAndType(userA.getId(), TransactionType.INCOME);
    UUID foodId = expenses.get(0).getId();
    UUID shopId = expenses.get(1).getId();
    UUID eduId = expenses.get(2).getId();
    UUID salaryId = incomes.get(0).getId();

    // 2. Create primary wallet & second wallet (to be archived after historical tx)
    String primaryWalletId = createCashWallet(tokenA, "Ví chính", "50000000.00", true);
    String archivedWalletId = createCashWallet(tokenA, "Ví cũ", "5000000.00", false);

    // Seed Dec 31 2025 23:30+07 (2025-12-31T16:30:00Z) in Food on primary wallet -> belongs to
    // 12/2025
    createTx(
        tokenA,
        primaryWalletId,
        foodId,
        "EXPENSE",
        "200000.00",
        "Ăn tối tất niên 2025",
        "2025-12-31T16:30:00Z");

    // Seed Jan 1 2026 00:30+07 (2025-12-31T17:30:00Z) on wallet that will be archived -> MUST
    // bucket into 01/2026!
    createTx(
        tokenA,
        archivedWalletId,
        eduId,
        "EXPENSE",
        "300000.00",
        "Khóa học đầu năm (ví sẽ lưu trữ)",
        "2025-12-31T17:30:00Z");

    // Archive the second wallet: its historical transaction MUST STILL count in Dashboard &
    // Budgets!
    mockMvc
        .perform(
            delete("/api/v1/wallets/{id}", archivedWalletId)
                .header(HttpHeaders.AUTHORIZATION, tokenA))
        .andExpect(status().isOk());

    // Seed active months for Food 5-previous-active-months average test ending M=10/2026:
    // M-5 (05/2026)=0, M-4 (06/2026)=62000, M-3 (07/2026)=0, M-2 (08/2026)=0, M-1 (09/2026)=35600
    createTx(
        tokenA, primaryWalletId, foodId, "EXPENSE", "62000.00", "Food T6", "2026-06-10T05:00:00Z");
    createTx(
        tokenA, primaryWalletId, foodId, "EXPENSE", "35600.00", "Food T9", "2026-09-10T05:00:00Z");
    createTx(
        tokenA,
        primaryWalletId,
        salaryId,
        "INCOME",
        "10000000.00",
        "Lương T10",
        "2026-10-01T05:00:00Z");

    // 3. Verify Dashboard MONTHLY (01/2026 vs 12/2025) includes archived wallet UTC+7 midnight tx
    mockMvc
        .perform(
            get("/api/v1/dashboard")
                .header(HttpHeaders.AUTHORIZATION, tokenA)
                .param("periodType", "MONTHLY")
                .param("month", "1")
                .param("year", "2026"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.summary.totalExpense").value(300000.00))
        .andExpect(jsonPath("$.data.summary.previousExpense").value(200000.00))
        .andExpect(jsonPath("$.data.summary.expenseChangePercent").value(50.0))
        .andExpect(jsonPath("$.data.summary.incomeChangePercent").value(0.0))
        .andExpect(jsonPath("$.data.categoryCount").value(1))
        .andExpect(jsonPath("$.data.categoryBreakdown[0].categoryId").value(eduId.toString()))
        .andExpect(jsonPath("$.data.trend.points.length()").value(6));

    // Verify Dashboard YEARLY 2026 (T1 has 300k, T6 62k, T9 35.6k; 2025 Dec tx NOT counted in T1
    // 2026!)
    mockMvc
        .perform(
            get("/api/v1/dashboard")
                .header(HttpHeaders.AUTHORIZATION, tokenA)
                .param("periodType", "YEARLY")
                .param("year", "2026"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.month").isEmpty())
        .andExpect(jsonPath("$.data.budgetSummary").isEmpty())
        .andExpect(jsonPath("$.data.trend.points.length()").value(12))
        .andExpect(jsonPath("$.data.trend.points[0].label").value("T1"))
        .andExpect(jsonPath("$.data.trend.points[0].totalExpense").value(300000.00));

    // 4. Create Total Budget & Food Category Budget in 10/2026 (1,000,000, threshold 80)
    String totalBudgetId = createBudget(tokenA, null, 10, 2026, "5000000.00", 80);
    String foodBudgetId = createBudget(tokenA, foodId, 10, 2026, "1000000.00", 80);

    // Duplicate same category/month/year -> 409 BUDGET_502
    mockMvc
        .perform(
            post("/api/v1/budgets")
                .header(HttpHeaders.AUTHORIZATION, tokenA)
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"categoryId": "%s", "month": 10, "year": 2026, "amountLimit": 900000.00}
                    """
                        .formatted(foodId)))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.errorCode").value("BUDGET_502"));

    // Stepwise expenses for Food in 10/2026 testing anti-spam alerts:
    // 850k (85%) -> 1 warning
    createTx(
        tokenA,
        primaryWalletId,
        foodId,
        "EXPENSE",
        "850000.00",
        "Tiệc T10",
        "2026-10-05T05:00:00Z");
    assertThat(notificationsForBudget(foodBudgetId))
        .singleElement()
        .satisfies(
            row ->
                assertThat((String) row.get("title"))
                    .startsWith(BudgetAlertServiceImpl.WARNING_TITLE_PREFIX));

    // +50k -> 900k (90%) -> still ONLY 1 warning!
    createTx(
        tokenA,
        primaryWalletId,
        foodId,
        "EXPENSE",
        "50000.00",
        "Cà phê T10",
        "2026-10-06T05:00:00Z");
    assertThat(notificationsForBudget(foodBudgetId)).hasSize(1);

    // +150k -> 1,050k (105%) -> 1 warning + 1 exceeded = 2
    createTx(
        tokenA, primaryWalletId, foodId, "EXPENSE", "150000.00", "Bún bò", "2026-10-07T05:00:00Z");
    List<Map<String, Object>> afterExceed = notificationsForBudget(foodBudgetId);
    assertThat(afterExceed).hasSize(2);
    assertThat(afterExceed)
        .anySatisfy(
            row -> {
              assertThat(row.get("type")).isEqualTo(NotificationType.BUDGET_ALERT.name());
              assertThat(row.get("action_status")).isNull();
              assertThat((String) row.get("title"))
                  .startsWith(BudgetAlertServiceImpl.EXCEEDED_TITLE_PREFIX);
            });

    // +100k -> 1,150k (115%) -> still ONLY 2 (no duplicate exceeded!)
    createTx(
        tokenA, primaryWalletId, foodId, "EXPENSE", "100000.00", "Trà sữa", "2026-10-08T05:00:00Z");
    assertThat(notificationsForBudget(foodBudgetId)).hasSize(2);

    // 5. Direct jump 0% -> 120% on Shopping budget in 10/2026 -> emits ONLY 1 [Vượt ngân sách], NO
    // warning!
    String shopBudgetId = createBudget(tokenA, shopId, 10, 2026, "1000000.00", 80);
    createTx(
        tokenA,
        primaryWalletId,
        shopId,
        "EXPENSE",
        "1200000.00",
        "Áo khoác",
        "2026-10-09T05:00:00Z");
    List<Map<String, Object>> shopNotifs = notificationsForBudget(shopBudgetId);
    assertThat(shopNotifs).hasSize(1);
    assertThat((String) shopNotifs.getFirst().get("title"))
        .startsWith(BudgetAlertServiceImpl.EXCEEDED_TITLE_PREFIX);

    // 6. PUT reducing Total Budget limit below current spent (5M -> 2M; spent is 2.35M = 117.5%)
    // triggers alert immediately!
    mockMvc
        .perform(
            put("/api/v1/budgets/{id}", totalBudgetId)
                .header(HttpHeaders.AUTHORIZATION, tokenA)
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"amountLimit": 2000000.00, "alertThreshold": 80}
                    """))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.status").value("EXCEEDED"));
    assertThat(notificationsForBudget(totalBudgetId))
        .singleElement()
        .satisfies(
            row ->
                assertThat((String) row.get("title"))
                    .startsWith(BudgetAlertServiceImpl.EXCEEDED_TITLE_PREFIX));

    // 7. Verify category-trend average ignores M (10/2026 = 1,150k) & zero months: (62000 +
    // 35600)/2 = 48800.00
    mockMvc
        .perform(
            get("/api/v1/budgets/category-trend")
                .header(HttpHeaders.AUTHORIZATION, tokenA)
                .param("categoryId", foodId.toString())
                .param("month", "10")
                .param("year", "2026"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.averageFivePreviousMonths").value(48800.00))
        .andExpect(jsonPath("$.data.points.length()").value(6));

    // Verify LARGE filter (>= 20% of 1,000,000 = 200,000) returns ONLY 850k tx, sorted DESC
    mockMvc
        .perform(
            get("/api/v1/budgets/{id}", foodBudgetId)
                .header(HttpHeaders.AUTHORIZATION, tokenA)
                .param("filter", "LARGE"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.dailyGroups").isEmpty())
        .andExpect(jsonPath("$.data.largeTransactions.length()").value(1))
        .andExpect(jsonPath("$.data.largeTransactions[0].amount").value(850000.00));

    // Verify Total Budget detail (categoryId == null) returns "Tổng chi tiêu" and daily groups
    // across categories
    mockMvc
        .perform(
            get("/api/v1/budgets/{id}", totalBudgetId)
                .header(HttpHeaders.AUTHORIZATION, tokenA)
                .param("filter", "ALL"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.budget.isTotalBudget").value(true))
        .andExpect(jsonPath("$.data.sixMonthTrend.categoryId").isEmpty())
        .andExpect(jsonPath("$.data.sixMonthTrend.categoryName").value("Tổng chi tiêu"))
        .andExpect(jsonPath("$.data.dailyGroups").isNotEmpty());

    // Cross-user isolation: User B gets 404 BUDGET_501
    mockMvc
        .perform(
            get("/api/v1/budgets/{id}", foodBudgetId).header(HttpHeaders.AUTHORIZATION, tokenB))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.errorCode").value("BUDGET_501"));

    // Hard-delete Food Budget -> GET returns 404, while its 2 notification rows SURVIVE with
    // budget_id == null
    mockMvc
        .perform(
            delete("/api/v1/budgets/{id}", foodBudgetId).header(HttpHeaders.AUTHORIZATION, tokenA))
        .andExpect(status().isOk());

    mockMvc
        .perform(
            get("/api/v1/budgets/{id}", foodBudgetId).header(HttpHeaders.AUTHORIZATION, tokenA))
        .andExpect(status().isNotFound());

    List<Map<String, Object>> userANotifsAfterDelete =
        jdbcTemplate.queryForList(
            "SELECT budget_id, type, title, action_status FROM notifications WHERE user_id = ?",
            userA.getId());
    // 2 from deleted Food budget (budget_id == null) + 1 Shop + 1 Total = 4 total
    assertThat(userANotifsAfterDelete).hasSize(4);
    assertThat(userANotifsAfterDelete.stream().filter(row -> row.get("budget_id") == null).count())
        .isEqualTo(2);
  }

  private List<Map<String, Object>> notificationsForBudget(String budgetIdStr) {
    UUID budgetId = UUID.fromString(budgetIdStr);
    return jdbcTemplate.queryForList(
        "SELECT budget_id, type, title, action_status FROM notifications WHERE user_id = ? AND budget_id = ?",
        userA.getId(),
        budgetId);
  }

  private String createCashWallet(String token, String name, String balance, boolean isDefault)
      throws Exception {
    String body =
        """
        {
          "name": "%s",
          "type": "CASH",
          "balance": %s,
          "isDefault": %s
        }
        """
            .formatted(name, balance, isDefault);
    MvcResult res =
        mockMvc
            .perform(
                post("/api/v1/wallets")
                    .header(HttpHeaders.AUTHORIZATION, token)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(body))
            .andExpect(status().isCreated())
            .andReturn();
    JsonNode root = objectMapper.readTree(res.getResponse().getContentAsString());
    return root.path("data").path("id").asText();
  }

  private void createTx(
      String token,
      String walletId,
      UUID categoryId,
      String type,
      String amount,
      String note,
      String transactionDate)
      throws Exception {
    String body =
        """
        {
          "walletId": "%s",
          "categoryId": "%s",
          "type": "%s",
          "amount": %s,
          "note": "%s",
          "transactionDate": "%s"
        }
        """
            .formatted(walletId, categoryId, type, amount, note, transactionDate);
    mockMvc
        .perform(
            post("/api/v1/transactions")
                .header(HttpHeaders.AUTHORIZATION, token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
        .andExpect(status().isCreated());
  }

  private String createBudget(
      String token, UUID categoryId, int month, int year, String amountLimit, int threshold)
      throws Exception {
    String catJson = categoryId != null ? "\"" + categoryId + "\"" : "null";
    String body =
        """
        {
          "categoryId": %s,
          "month": %d,
          "year": %d,
          "amountLimit": %s,
          "alertThreshold": %d
        }
        """
            .formatted(catJson, month, year, amountLimit, threshold);
    MvcResult res =
        mockMvc
            .perform(
                post("/api/v1/budgets")
                    .header(HttpHeaders.AUTHORIZATION, token)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(body))
            .andExpect(status().isCreated())
            .andReturn();
    return objectMapper
        .readTree(res.getResponse().getContentAsString())
        .path("data")
        .path("id")
        .asText();
  }
}
