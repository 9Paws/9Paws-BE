package com.ninepaws.backend.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.ninepaws.backend.entities.Provider;
import com.ninepaws.backend.entities.User;
import com.ninepaws.backend.enums.AuthProvider;
import com.ninepaws.backend.repositories.ProviderRepository;
import com.ninepaws.backend.repositories.UserRepository;
import com.ninepaws.backend.security.JwtService;
import com.ninepaws.backend.services.impl.DailyReminderScheduler;
import com.ninepaws.backend.services.impl.RecurringDueProcessor;
import com.ninepaws.backend.utils.PeriodUtils;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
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

@SpringBootTest(
    properties = {"management.health.mail.enabled=false", "app.scheduling.enabled=false"})
@AutoConfigureMockMvc
class Wave3RecurringAndSplitBillHttpIntegrationTest {

  private static final UUID FOOD_CATEGORY_ID =
      UUID.fromString("b0000001-0000-0000-0000-000000000001");

  @Autowired private MockMvc mockMvc;
  @Autowired private UserRepository userRepository;
  @Autowired private ProviderRepository providerRepository;
  @Autowired private JwtService jwtService;
  @Autowired private RecurringDueProcessor recurringDueProcessor;
  @Autowired private DailyReminderScheduler dailyReminderScheduler;
  @Autowired private JdbcTemplate jdbcTemplate;

  private final ObjectMapper objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());

  private User userA;
  private User userB;
  private String tokenA;
  private String tokenB;

  @BeforeEach
  void setUp() {
    String suffix = UUID.randomUUID().toString().substring(0, 8);
    userA =
        userRepository.saveAndFlush(
            User.builder()
                .fullName("Tiến Chủ Xị")
                .email("wave3-host-" + suffix + "@test.com")
                .passwordHash("$2a$10$dummyhashfortestingonly123456789012345")
                .authProvider(AuthProvider.LOCAL)
                .emailVerified(true)
                .dailyReminderEnabled(true)
                .dailyReminderTime(LocalTime.of(0, 0))
                .build());
    userB =
        userRepository.saveAndFlush(
            User.builder()
                .fullName("Người Dùng Khác")
                .email("wave3-other-" + suffix + "@test.com")
                .passwordHash("$2a$10$dummyhashfortestingonly123456789012345")
                .authProvider(AuthProvider.LOCAL)
                .emailVerified(true)
                .dailyReminderEnabled(false)
                .dailyReminderTime(LocalTime.of(21, 0))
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
    List<UUID> userIds = List.of(userA.getId(), userB.getId());
    for (UUID uid : userIds) {
      jdbcTemplate.update("DELETE FROM notifications WHERE user_id = ?", uid);
      jdbcTemplate.update(
          """
          DELETE FROM bill_item_shares WHERE participant_id IN (
              SELECT bp.id FROM bill_participants bp
              JOIN split_bills sb ON bp.bill_id = sb.id
              JOIN wallets w ON sb.receiving_wallet_id = w.id
              WHERE w.user_id = ?
          )
          """,
          uid);
      jdbcTemplate.update(
          """
          DELETE FROM bill_items WHERE bill_id IN (
              SELECT sb.id FROM split_bills sb
              JOIN wallets w ON sb.receiving_wallet_id = w.id
              WHERE w.user_id = ?
          )
          """,
          uid);
      jdbcTemplate.update(
          """
          DELETE FROM bill_participants WHERE bill_id IN (
              SELECT sb.id FROM split_bills sb
              JOIN wallets w ON sb.receiving_wallet_id = w.id
              WHERE w.user_id = ?
          )
          """,
          uid);
      jdbcTemplate.update(
          """
          DELETE FROM split_bills WHERE receiving_wallet_id IN (
              SELECT w.id FROM wallets w WHERE w.user_id = ?
          )
          """,
          uid);
      jdbcTemplate.update(
          """
          DELETE FROM recurring_transactions WHERE wallet_id IN (
              SELECT w.id FROM wallets w WHERE w.user_id = ?
          )
          """,
          uid);
      jdbcTemplate.update(
          """
          DELETE FROM transactions WHERE wallet_id IN (
              SELECT w.id FROM wallets w WHERE w.user_id = ?
          )
          """,
          uid);
      jdbcTemplate.update("DELETE FROM budgets WHERE user_id = ?", uid);
      jdbcTemplate.update("DELETE FROM wallets WHERE user_id = ?", uid);
      jdbcTemplate.update("DELETE FROM users WHERE id = ?", uid);
    }
  }

  @Test
  @DisplayName(
      "End-to-end Wave 3: Auth/Public permitAll, Recurring->Confirm->BudgetAlert, DailyReminder idempotency, SplitBill BY_ITEM + VietQR + Settlement + Revert + Guards + Cross-user 404")
  void shouldExecuteFullWave3EndToEndFlows() throws Exception {
    // 1. Unauthenticated blocked on private endpoints
    mockMvc.perform(get("/api/v1/recurring-transactions")).andExpect(status().isUnauthorized());
    mockMvc.perform(get("/api/v1/notifications")).andExpect(status().isUnauthorized());
    mockMvc.perform(get("/api/v1/split-bills")).andExpect(status().isUnauthorized());

    // Setup VCB wallet (5,000,000.00 VND) and current-month budget for FOOD (500,000 limit, 80%
    // threshold)
    Provider vcbProvider = providerRepository.findByCode("VCB").orElseThrow();
    MvcResult walletRes =
        mockMvc
            .perform(
                post("/api/v1/wallets")
                    .header(HttpHeaders.AUTHORIZATION, tokenA)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        """
                        {
                          "name": "Vietcombank Chính",
                          "type": "BANK",
                          "providerId": "%s",
                          "balance": 5000000.00,
                          "isDefault": true
                        }
                        """
                            .formatted(vcbProvider.getId())))
            .andExpect(status().isCreated())
            .andReturn();
    UUID vcbWalletId =
        UUID.fromString(
            objectMapper
                .readTree(walletRes.getResponse().getContentAsString())
                .path("data")
                .path("id")
                .asText());

    LocalDate todayVn = PeriodUtils.today(Clock.system(PeriodUtils.BUSINESS_ZONE));
    mockMvc
        .perform(
            post("/api/v1/budgets")
                .header(HttpHeaders.AUTHORIZATION, tokenA)
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {
                      "categoryId": "%s",
                      "month": %d,
                      "year": %d,
                      "amountLimit": 500000.00,
                      "alertThreshold": 80
                    }
                    """
                        .formatted(FOOD_CATEGORY_ID, todayVn.getMonthValue(), todayVn.getYear())))
        .andExpect(status().isCreated());

    // 2. Recurring schedule (MONTHLY dayOfPeriod=31 on 2026-01-31) -> Scheduler -> Notification
    // confirm (custom 450k) -> Budget alert -> Double confirm 409
    MvcResult recurringRes =
        mockMvc
            .perform(
                post("/api/v1/recurring-transactions")
                    .header(HttpHeaders.AUTHORIZATION, tokenA)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        """
                        {
                          "walletId": "%s",
                          "categoryId": "%s",
                          "title": "Ăn trưa văn phòng",
                          "type": "EXPENSE",
                          "estimatedAmount": 300000.00,
                          "frequency": "MONTHLY",
                          "dayOfPeriod": 31,
                          "startDate": "2026-01-31"
                        }
                        """
                            .formatted(vcbWalletId, FOOD_CATEGORY_ID)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.nextOccurrenceDate").value("2026-01-31"))
            .andReturn();
    UUID recurringId =
        UUID.fromString(
            objectMapper
                .readTree(recurringRes.getResponse().getContentAsString())
                .path("data")
                .path("id")
                .asText());

    recurringDueProcessor.processDueTemplate(recurringId, LocalDate.of(2026, 1, 31));

    mockMvc
        .perform(
            get("/api/v1/recurring-transactions/{id}", recurringId)
                .header(HttpHeaders.AUTHORIZATION, tokenA))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.nextOccurrenceDate").value("2026-02-28"));

    MvcResult recNotiList =
        mockMvc
            .perform(
                get("/api/v1/notifications")
                    .header(HttpHeaders.AUTHORIZATION, tokenA)
                    .param("type", "RECURRING_DUE")
                    .param("unreadOnly", "true"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.items.length()").value(1))
            .andExpect(jsonPath("$.data.items[0].actionStatus").value("PENDING"))
            .andReturn();
    UUID notiId =
        UUID.fromString(
            objectMapper
                .readTree(recNotiList.getResponse().getContentAsString())
                .path("data")
                .path("items")
                .get(0)
                .path("id")
                .asText());

    mockMvc
        .perform(
            post("/api/v1/notifications/{id}/confirm", notiId)
                .header(HttpHeaders.AUTHORIZATION, tokenA)
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {
                      "actualAmount": 450000.00,
                      "note": "Ăn trưa thực tế",
                      "transactionDate": "%s"
                    }
                    """
                        .formatted(Instant.now().toString())))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.actionStatus").value("CONFIRMED"))
        .andExpect(jsonPath("$.data.isRead").value(true))
        .andExpect(jsonPath("$.data.createdTransactionId").isNotEmpty());

    // Confirm second time -> 409 NOTI_653
    mockMvc
        .perform(
            post("/api/v1/notifications/{id}/confirm", notiId)
                .header(HttpHeaders.AUTHORIZATION, tokenA))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.errorCode").value("NOTI_653"));

    // Wallet balance should be 5,000,000 - 450,000 = 4,550,000.00 and BUDGET_ALERT emitted
    mockMvc
        .perform(get("/api/v1/wallets/{id}", vcbWalletId).header(HttpHeaders.AUTHORIZATION, tokenA))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.balance").value(4550000.00));

    mockMvc
        .perform(
            get("/api/v1/notifications")
                .header(HttpHeaders.AUTHORIZATION, tokenA)
                .param("type", "BUDGET_ALERT"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.items.length()").value(1));

    // 3. Daily reminder idempotency across 2 scheduler ticks on same UTC+7 day
    dailyReminderScheduler.sendDailyReminders();
    dailyReminderScheduler.sendDailyReminders();
    mockMvc
        .perform(
            get("/api/v1/notifications")
                .header(HttpHeaders.AUTHORIZATION, tokenA)
                .param("type", "DAILY_REMINDER"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.items.length()").value(1));

    // 4. Split Bill BY_ITEM + duplicate friend names + recordHostExpense + public web + settlement
    // + guards + revert + delete
    MvcResult splitCreateRes =
        mockMvc
            .perform(
                post("/api/v1/split-bills")
                    .header(HttpHeaders.AUTHORIZATION, tokenA)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        """
                        {
                          "receivingWalletId": "%s",
                          "title": "Lẩu Haidilao",
                          "tag": "Ăn uống",
                          "totalAmount": 1000000.00,
                          "splitMethod": "BY_ITEM",
                          "eventDate": "%s",
                          "locationName": "Landmark 81",
                          "vietqrAccountNo": "1029384756",
                          "vietqrAccountName": "NGUYEN VAN TIEN",
                          "recordHostExpense": true,
                          "participants": [
                            {"name": "Tiến", "isHost": true},
                            {"name": "Nam", "isHost": false},
                            {"name": "Nam", "isHost": false}
                          ],
                          "items": [
                            {
                              "name": "Nồi lẩu 2 ngăn",
                              "quantity": 1,
                              "unitPrice": 1000000.00,
                              "sharedParticipantIndexes": [0, 1, 2]
                            }
                          ]
                        }
                        """
                            .formatted(vcbWalletId, Instant.now().toString())))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.httpStatus").value(201))
            .andExpect(jsonPath("$.data.totalToCollect").value(666666.00))
            .andReturn();

    JsonNode billData =
        objectMapper.readTree(splitCreateRes.getResponse().getContentAsString()).path("data");
    UUID billId = UUID.fromString(billData.path("id").asText());
    String shareToken = billData.path("shareToken").asText();
    assertThat(shareToken.length()).isGreaterThanOrEqualTo(32);

    UUID friend1Id = null;
    for (JsonNode p : billData.path("participants")) {
      if (!p.path("isHost").asBoolean()) {
        friend1Id = UUID.fromString(p.path("id").asText());
        assertThat(p.path("vietqrPayload").asText()).matches("^000201010212.*6304[0-9A-F]{4}$");
        break;
      }
    }
    assertThat(friend1Id).isNotNull();

    // Host expense (1,000,000.00) debited wallet: 4,550,000 - 1,000,000 = 3,550,000.00
    mockMvc
        .perform(get("/api/v1/wallets/{id}", vcbWalletId).header(HttpHeaders.AUTHORIZATION, tokenA))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.balance").value(3550000.00));

    // Public GET WITHOUT JWT succeeds and exposes no sensitive owner fields
    mockMvc
        .perform(get("/api/v1/public/split-bills/{shareToken}", shareToken))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.title").value("Lẩu Haidilao"))
        .andExpect(jsonPath("$.data.vietqrBankBin").value("970436"))
        .andExpect(jsonPath("$.data.receivingWallet").doesNotExist())
        .andExpect(jsonPath("$.data.receivingWalletId").doesNotExist())
        .andExpect(jsonPath("$.data.userId").doesNotExist())
        .andExpect(jsonPath("$.data.participants[0].transactionId").doesNotExist());

    // Public POST confirm-transfer WITHOUT JWT moves friend1 to PENDING_CONFIRMATION without
    // touching wallet
    mockMvc
        .perform(
            post(
                "/api/v1/public/split-bills/{shareToken}/participants/{participantId}/confirm-transfer",
                shareToken,
                friend1Id))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.status").value("COLLECTING"))
        .andExpect(jsonPath("$.data.paidFriendsCount").value(0))
        .andExpect(jsonPath("$.data.participants[1].paymentStatus").value("PENDING_CONFIRMATION"))
        .andExpect(jsonPath("$.data.participants[1].vietqrPayload").isNotEmpty());

    mockMvc
        .perform(get("/api/v1/wallets/{id}", vcbWalletId).header(HttpHeaders.AUTHORIZATION, tokenA))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.balance").value(3550000.00));

    // Host sees unread SPLIT_BILL_TRANSFER_PENDING notification with splitBillId & participantId
    mockMvc
        .perform(
            get("/api/v1/notifications")
                .header(HttpHeaders.AUTHORIZATION, tokenA)
                .param("type", "SPLIT_BILL_TRANSFER_PENDING")
                .param("unreadOnly", "true"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.items.length()").value(1))
        .andExpect(jsonPath("$.data.items[0].splitBillId").value(billId.toString()))
        .andExpect(jsonPath("$.data.items[0].participantId").value(friend1Id.toString()))
        .andExpect(jsonPath("$.data.items[0].actionStatus").value("PENDING"))
        .andExpect(jsonPath("$.data.items[0].isRead").value(false));

    // Duplicate public confirm-transfer is idempotent (still 1 notification)
    mockMvc
        .perform(
            post(
                "/api/v1/public/split-bills/{shareToken}/participants/{participantId}/confirm-transfer",
                shareToken,
                friend1Id))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.participants[1].paymentStatus").value("PENDING_CONFIRMATION"));

    mockMvc
        .perform(
            get("/api/v1/notifications")
                .header(HttpHeaders.AUTHORIZATION, tokenA)
                .param("type", "SPLIT_BILL_TRANSFER_PENDING"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.items.length()").value(1));

    // Settle friend1 via PAID_TRANSFER -> credits 333,333.00 to VCB (3,883,333.00) & marks
    // notification CONFIRMED
    MvcResult settleRes =
        mockMvc
            .perform(
                patch("/api/v1/split-bills/{billId}/participants/{pid}/status", billId, friend1Id)
                    .header(HttpHeaders.AUTHORIZATION, tokenA)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"paymentStatus\":\"PAID_TRANSFER\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("COLLECTING"))
            .andExpect(jsonPath("$.data.paidFriendsCount").value(1))
            .andReturn();

    mockMvc
        .perform(
            get("/api/v1/notifications")
                .header(HttpHeaders.AUTHORIZATION, tokenA)
                .param("type", "SPLIT_BILL_TRANSFER_PENDING"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.items[0].actionStatus").value("CONFIRMED"))
        .andExpect(jsonPath("$.data.items[0].isRead").value(true));

    // Confirm-transfer after host settled -> 409 SPLIT_711
    mockMvc
        .perform(
            post(
                "/api/v1/public/split-bills/{shareToken}/participants/{participantId}/confirm-transfer",
                shareToken,
                friend1Id))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.errorCode").value("SPLIT_711"));

    UUID settlementTxId = null;
    for (JsonNode p :
        objectMapper
            .readTree(settleRes.getResponse().getContentAsString())
            .path("data")
            .path("participants")) {
      if (friend1Id.toString().equals(p.path("id").asText())) {
        settlementTxId = UUID.fromString(p.path("transactionId").asText());
      }
    }
    assertThat(settlementTxId).isNotNull();

    mockMvc
        .perform(get("/api/v1/wallets/{id}", vcbWalletId).header(HttpHeaders.AUTHORIZATION, tokenA))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.balance").value(3883333.00));

    // Authenticated GET /api/v1/split-bills list endpoint with keyword & status filter
    mockMvc
        .perform(
            get("/api/v1/split-bills")
                .header(HttpHeaders.AUTHORIZATION, tokenA)
                .param("status", "COLLECTING")
                .param("keyword", "Haidilao"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.items.length()").value(1))
        .andExpect(jsonPath("$.data.items[0].progressPercent").value(50.0));

    // Manual DELETE /api/v1/transactions/{settlementTxId} -> 409 TX_403
    mockMvc
        .perform(
            delete("/api/v1/transactions/{id}", settlementTxId)
                .header(HttpHeaders.AUTHORIZATION, tokenA))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.errorCode").value("TX_403"));

    // DELETE /api/v1/split-bills/{billId} while settled -> 409 SPLIT_707
    mockMvc
        .perform(
            delete("/api/v1/split-bills/{id}", billId).header(HttpHeaders.AUTHORIZATION, tokenA))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.errorCode").value("SPLIT_707"));

    // Cross-user isolation: userB gets 404 across recurring, notification, and split-bill resources
    mockMvc
        .perform(
            get("/api/v1/recurring-transactions/{id}", recurringId)
                .header(HttpHeaders.AUTHORIZATION, tokenB))
        .andExpect(status().isNotFound());
    mockMvc
        .perform(
            patch("/api/v1/notifications/{id}/read", notiId)
                .header(HttpHeaders.AUTHORIZATION, tokenB))
        .andExpect(status().isNotFound());
    mockMvc
        .perform(get("/api/v1/split-bills/{id}", billId).header(HttpHeaders.AUTHORIZATION, tokenB))
        .andExpect(status().isNotFound());
    mockMvc
        .perform(
            delete("/api/v1/split-bills/{id}", billId).header(HttpHeaders.AUTHORIZATION, tokenB))
        .andExpect(status().isNotFound());

    // Revert friend1 back to UNPAID -> balance drops back to 3,550,000.00
    mockMvc
        .perform(
            patch("/api/v1/split-bills/{billId}/participants/{pid}/status", billId, friend1Id)
                .header(HttpHeaders.AUTHORIZATION, tokenA)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"paymentStatus\":\"UNPAID\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.status").value("COLLECTING"))
        .andExpect(jsonPath("$.data.paidFriendsCount").value(0));

    mockMvc
        .perform(get("/api/v1/wallets/{id}", vcbWalletId).header(HttpHeaders.AUTHORIZATION, tokenA))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.balance").value(3550000.00));

    // Delete split bill now succeeds cleanly
    mockMvc
        .perform(
            delete("/api/v1/split-bills/{id}", billId).header(HttpHeaders.AUTHORIZATION, tokenA))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.httpStatus").value(200));

    mockMvc
        .perform(get("/api/v1/split-bills/{id}", billId).header(HttpHeaders.AUTHORIZATION, tokenA))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.errorCode").value("SPLIT_701"));
  }
}
