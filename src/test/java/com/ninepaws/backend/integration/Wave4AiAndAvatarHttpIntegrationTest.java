package com.ninepaws.backend.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.ninepaws.backend.constants.RedisKeyConstants;
import com.ninepaws.backend.entities.Provider;
import com.ninepaws.backend.entities.User;
import com.ninepaws.backend.enums.AuthProvider;
import com.ninepaws.backend.repositories.ProviderRepository;
import com.ninepaws.backend.repositories.UserRepository;
import com.ninepaws.backend.security.JwtService;
import com.ninepaws.backend.utils.PeriodUtils;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.DeleteObjectResponse;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectResponse;

@SpringBootTest(
    properties = {
      "management.health.mail.enabled=false",
      "app.scheduling.enabled=false",
      "spring.ai.google.genai.api-key=test-key-for-mock",
      "app.s3.endpoint=https://ninepaws.dpdns.org:8443",
      "app.s3.public-url=https://ninepaws.dpdns.org:8443",
      "app.s3.bucket=ninepaws-images",
      "app.s3.access-key=test-access",
      "app.s3.secret-key=test-secret"
    })
@AutoConfigureMockMvc
class Wave4AiAndAvatarHttpIntegrationTest {

  private static final UUID FOOD_CATEGORY_ID =
      UUID.fromString("b0000001-0000-0000-0000-000000000001");

  @Autowired private MockMvc mockMvc;
  @Autowired private UserRepository userRepository;
  @Autowired private ProviderRepository providerRepository;
  @Autowired private JwtService jwtService;
  @Autowired private JdbcTemplate jdbcTemplate;
  @Autowired private StringRedisTemplate stringRedisTemplate;

  @MockitoBean private ChatModel chatModel;
  @MockitoBean private S3Client s3Client;

  private final ObjectMapper objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());

  private User userA;
  private User userB;
  private String tokenA;
  private String tokenB;

  @BeforeEach
  void setUp() {
    when(chatModel.getOptions()).thenReturn(ToolCallingChatOptions.builder().build());
    when(s3Client.putObject(any(PutObjectRequest.class), any(RequestBody.class)))
        .thenReturn(PutObjectResponse.builder().build());
    when(s3Client.deleteObject(any(DeleteObjectRequest.class)))
        .thenReturn(DeleteObjectResponse.builder().build());

    String suffix = UUID.randomUUID().toString().substring(0, 8);
    userA =
        userRepository.saveAndFlush(
            User.builder()
                .fullName("Mai AI User")
                .email("wave4-a-" + suffix + "@test.com")
                .passwordHash("$2a$10$dummyhashfortestingonly123456789012345")
                .authProvider(AuthProvider.LOCAL)
                .emailVerified(true)
                .dailyReminderEnabled(false)
                .dailyReminderTime(LocalTime.of(21, 0))
                .build());
    userB =
        userRepository.saveAndFlush(
            User.builder()
                .fullName("Other User")
                .email("wave4-b-" + suffix + "@test.com")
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
      jdbcTemplate.update("DELETE FROM chat_messages WHERE user_id = ?", uid);
      jdbcTemplate.update("DELETE FROM notifications WHERE user_id = ?", uid);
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
      stringRedisTemplate.delete(RedisKeyConstants.chatRateLimitKey(uid));
    }
  }

  @Test
  @DisplayName(
      "End-to-end Wave 4: Auth guards, ADD_TRANSACTION draft->patch->confirm->BUDGET_ALERT->409, ADVISOR_RAG + isolation, S3 Avatar upload/delete")
  void shouldExecuteFullWave4EndToEndFlows() throws Exception {
    // 1. Unauthenticated access rejected with 401
    mockMvc.perform(get("/api/v1/chat/messages")).andExpect(status().isUnauthorized());
    mockMvc.perform(get("/api/v1/chat/suggestions")).andExpect(status().isUnauthorized());
    mockMvc.perform(multipart("/api/v1/users/me/avatar")).andExpect(status().isUnauthorized());
    mockMvc.perform(delete("/api/v1/users/me/avatar")).andExpect(status().isUnauthorized());

    // Setup VCB default wallet (2,000,000.00 VND) and FOOD budget (500,000.00 VND, threshold 80%)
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
                          "name": "Thẻ VCB",
                          "type": "BANK",
                          "providerId": "%s",
                          "balance": 2000000.00,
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

    // 2. ADD_TRANSACTION -> PENDING draft -> PATCH draft -> Confirm -> AI_CHAT tx + BudgetAlert +
    // 409 idempotency
    String draftJsonResponse =
        """
        ```json
        {
          "readyForDraft": true,
          "assistantMessage": "Miu Miu đã bóc tách xong giao dịch, bạn kiểm tra lại nha!",
          "type": "EXPENSE",
          "amount": 450000,
          "note": "Lẩu hải sản",
          "categoryId": "%s",
          "walletId": null,
          "transactionDateIso": null
        }
        ```
        """
            .formatted(FOOD_CATEGORY_ID);
    when(chatModel.call(any(Prompt.class)))
        .thenReturn(
            new ChatResponse(List.of(new Generation(new AssistantMessage(draftJsonResponse)))));

    MvcResult sendDraftRes =
        mockMvc
            .perform(
                post("/api/v1/chat/messages")
                    .header(HttpHeaders.AUTHORIZATION, tokenA)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        """
                        {
                          "chatMode": "ADD_TRANSACTION",
                          "content": "Tối nay đi ăn lẩu hải sản hết 450k nha Miu Miu"
                        }
                        """))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.botMessage.metadata.draftStatus").value("PENDING"))
            .andExpect(
                jsonPath("$.data.botMessage.metadata.walletId").value(vcbWalletId.toString()))
            .andExpect(jsonPath("$.data.botMessage.confirmedTransactionId").isEmpty())
            .andReturn();

    UUID draftMessageId =
        UUID.fromString(
            objectMapper
                .readTree(sendDraftRes.getResponse().getContentAsString())
                .path("data")
                .path("botMessage")
                .path("id")
                .asText());

    // Wallet balance remains untouched before confirmation
    mockMvc
        .perform(get("/api/v1/wallets/{id}", vcbWalletId).header(HttpHeaders.AUTHORIZATION, tokenA))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.balance").value(2000000.00));

    // User edits draft to 460,000.00
    mockMvc
        .perform(
            patch("/api/v1/chat/messages/{id}/draft", draftMessageId)
                .header(HttpHeaders.AUTHORIZATION, tokenA)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"amount\": 460000.00, \"note\": \"Lẩu hải sản cuối tuần\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.metadata.draftStatus").value("PENDING"))
        .andExpect(jsonPath("$.data.metadata.amount").value(460000.00))
        .andExpect(jsonPath("$.data.metadata.note").value("Lẩu hải sản cuối tuần"));

    // Cross-user isolation: userB receives 404 CHAT_801
    mockMvc
        .perform(
            patch("/api/v1/chat/messages/{id}/draft", draftMessageId)
                .header(HttpHeaders.AUTHORIZATION, tokenB)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"amount\": 1000}"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.errorCode").value("CHAT_801"));

    mockMvc
        .perform(
            post("/api/v1/chat/messages/{id}/confirm-transaction", draftMessageId)
                .header(HttpHeaders.AUTHORIZATION, tokenB))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.errorCode").value("CHAT_801"));

    // Confirm transaction draft atomically -> AI_CHAT ledger + 1,540,000 balance + BUDGET_ALERT
    MvcResult confirmRes =
        mockMvc
            .perform(
                post("/api/v1/chat/messages/{id}/confirm-transaction", draftMessageId)
                    .header(HttpHeaders.AUTHORIZATION, tokenA))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.chatMessage.metadata.draftStatus").value("CONFIRMED"))
            .andExpect(jsonPath("$.data.chatMessage.metadata.walletBalanceAfter").value(1540000.00))
            .andExpect(jsonPath("$.data.chatMessage.confirmedTransactionId").isNotEmpty())
            .andExpect(jsonPath("$.data.transaction.source").value("AI_CHAT"))
            .andExpect(jsonPath("$.data.transaction.amount").value(460000.00))
            .andExpect(jsonPath("$.data.walletBalanceAfter").value(1540000.00))
            .andReturn();

    String confirmedTxId =
        objectMapper
            .readTree(confirmRes.getResponse().getContentAsString())
            .path("data")
            .path("transaction")
            .path("id")
            .asText();

    // Double confirm -> 409 CHAT_803
    mockMvc
        .perform(
            post("/api/v1/chat/messages/{id}/confirm-transaction", draftMessageId)
                .header(HttpHeaders.AUTHORIZATION, tokenA))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.errorCode").value("CHAT_803"));

    // Verify DB wallet balance & BUDGET_ALERT emitted (460k / 500k = 92% >= 80%)
    mockMvc
        .perform(get("/api/v1/wallets/{id}", vcbWalletId).header(HttpHeaders.AUTHORIZATION, tokenA))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.balance").value(1540000.00));

    mockMvc
        .perform(
            get("/api/v1/notifications")
                .header(HttpHeaders.AUTHORIZATION, tokenA)
                .param("type", "BUDGET_ALERT"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.items.length()").value(1));

    // 3. ADVISOR_RAG, history, suggestions & clear history preserving ledger Transaction
    when(chatModel.call(any(Prompt.class)))
        .thenReturn(
            new ChatResponse(
                List.of(
                    new Generation(
                        new AssistantMessage(
                            "Tháng này bạn đã tiêu 460.000 đ.\n---ADVICE---\nSắp chạm ngưỡng ngân sách Ăn uống rồi nha!")))));

    mockMvc
        .perform(
            post("/api/v1/chat/messages")
                .header(HttpHeaders.AUTHORIZATION, tokenA)
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {
                      "chatMode": "ADVISOR_RAG",
                      "content": "Tháng này tiêu ăn uống sao rồi Miu Miu?"
                    }
                    """))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.data.botMessage.content").value("Tháng này bạn đã tiêu 460.000 đ."))
        .andExpect(
            jsonPath("$.data.botMessage.metadata.advice")
                .value("Sắp chạm ngưỡng ngân sách Ăn uống rồi nha!"));

    mockMvc
        .perform(
            get("/api/v1/chat/messages")
                .header(HttpHeaders.AUTHORIZATION, tokenA)
                .param("mode", "ADVISOR_RAG"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.items.length()").value(2));

    mockMvc
        .perform(get("/api/v1/chat/suggestions").header(HttpHeaders.AUTHORIZATION, tokenA))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.advisorSuggestions").isNotEmpty())
        .andExpect(jsonPath("$.data.addTransactionSuggestions").isNotEmpty());

    mockMvc
        .perform(delete("/api/v1/chat/messages").header(HttpHeaders.AUTHORIZATION, tokenA))
        .andExpect(status().isOk());

    mockMvc
        .perform(get("/api/v1/chat/messages").header(HttpHeaders.AUTHORIZATION, tokenA))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.items.length()").value(0));

    // Confirmed Transaction survives chat history deletion
    mockMvc
        .perform(
            get("/api/v1/transactions/{id}", confirmedTxId)
                .header(HttpHeaders.AUTHORIZATION, tokenA))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.source").value("AI_CHAT"))
        .andExpect(jsonPath("$.data.amount").value(460000.00));

    // 4. Module 1 MinIO S3 Avatar Upload (PNG Magic Bytes), spoofed SVG reject, & Delete
    byte[] validPng =
        new byte[] {(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00, 0x00};
    MockMultipartFile pngFile = new MockMultipartFile("file", "avatar.png", "image/png", validPng);

    MvcResult uploadRes =
        mockMvc
            .perform(
                multipart("/api/v1/users/me/avatar")
                    .file(pngFile)
                    .header(HttpHeaders.AUTHORIZATION, tokenA))
            .andExpect(status().isOk())
            .andReturn();

    JsonNode uploadData =
        objectMapper.readTree(uploadRes.getResponse().getContentAsString()).path("data");
    String uploadedAvatarUrl = uploadData.path("avatarUrl").asText();
    assertThat(uploadedAvatarUrl)
        .startsWith(
            "https://ninepaws.dpdns.org:8443/ninepaws-images/avatars/" + userA.getId() + "/")
        .endsWith(".png");

    mockMvc
        .perform(get("/api/v1/users/me").header(HttpHeaders.AUTHORIZATION, tokenA))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.avatarUrl").value(uploadedAvatarUrl));

    // Spoofed SVG disguised with image/png Content-Type -> 400 FILE_902
    MockMultipartFile spoofedSvg =
        new MockMultipartFile(
            "file",
            "evil.png",
            "image/png",
            "<svg onload='alert(1)'></svg>".getBytes(StandardCharsets.UTF_8));
    mockMvc
        .perform(
            multipart("/api/v1/users/me/avatar")
                .file(spoofedSvg)
                .header(HttpHeaders.AUTHORIZATION, tokenA))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.errorCode").value("FILE_902"));

    // Delete avatar -> S3Client.deleteObject invoked & DB avatarUrl cleared
    mockMvc
        .perform(delete("/api/v1/users/me/avatar").header(HttpHeaders.AUTHORIZATION, tokenA))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.avatarUrl").isEmpty());

    verify(s3Client).deleteObject(any(DeleteObjectRequest.class));
    mockMvc
        .perform(get("/api/v1/users/me").header(HttpHeaders.AUTHORIZATION, tokenA))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.avatarUrl").isEmpty());

    // 5. Redis Rate Limit E2E: over limit returns 429 CHAT_806 and self-heals missing -1 TTL
    String rateKeyB = RedisKeyConstants.chatRateLimitKey(userB.getId());
    stringRedisTemplate.opsForValue().set(rateKeyB, "20");
    mockMvc
        .perform(
            post("/api/v1/chat/messages")
                .header(HttpHeaders.AUTHORIZATION, tokenB)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"chatMode\": \"ADVISOR_RAG\", \"content\": \"Hi\"}"))
        .andExpect(status().isTooManyRequests())
        .andExpect(jsonPath("$.errorCode").value("CHAT_806"));

    Long healedTtl = stringRedisTemplate.getExpire(rateKeyB);
    assertThat(healedTtl).isNotNull().isPositive().isLessThanOrEqualTo(60L);
  }
}
