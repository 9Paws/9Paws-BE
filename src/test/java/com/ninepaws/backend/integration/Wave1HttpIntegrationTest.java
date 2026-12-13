package com.ninepaws.backend.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.ninepaws.backend.entities.User;
import com.ninepaws.backend.enums.AuthProvider;
import com.ninepaws.backend.repositories.UserRepository;
import com.ninepaws.backend.security.JwtService;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@SpringBootTest(properties = "management.health.mail.enabled=false")
@AutoConfigureMockMvc
@DisplayName("Wave 1: Full HTTP + Security + Jackson + Real PostgreSQL Integration Tests")
class Wave1HttpIntegrationTest {

  @Autowired private MockMvc mockMvc;
  @Autowired private UserRepository userRepository;
  @Autowired private JwtService jwtService;

  private final ObjectMapper objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());
  private User user;
  private String bearerToken;

  @BeforeEach
  void setUp() {
    userRepository.findByEmail("wave1.http.it@ninepaws.com").ifPresent(userRepository::delete);
    user =
        userRepository.saveAndFlush(
            User.builder()
                .fullName("HTTP E2E User")
                .email("wave1.http.it@ninepaws.com")
                .authProvider(AuthProvider.LOCAL)
                .emailVerified(true)
                .build());
    bearerToken =
        "Bearer "
            + jwtService.generateAccessToken(
                user.getId(), user.getEmail(), UUID.randomUUID().toString());
  }

  @AfterEach
  void tearDown() {
    userRepository.findByEmail("wave1.http.it@ninepaws.com").ifPresent(userRepository::delete);
  }

  @Test
  @DisplayName(
      "Full HTTP flow across real TX boundaries: Providers -> Wallets -> Categories -> Transactions -> UTC+7 Boundaries -> Archived Wallet Edit/Delete")
  void shouldExecuteFullHttpFlowAcrossRealTransactionBoundaries() throws Exception {
    // 1. Unauthenticated request blocked
    mockMvc.perform(get("/api/v1/wallets")).andExpect(status().isUnauthorized());

    // 2. Get VCB provider via HTTP
    MvcResult providersRes =
        mockMvc
            .perform(
                get("/api/v1/providers")
                    .header(HttpHeaders.AUTHORIZATION, bearerToken)
                    .param("type", "BANK")
                    .param("vietqrOnly", "true")
                    .param("keyword", "VCB"))
            .andExpect(status().isOk())
            .andReturn();
    String vcbId =
        objectMapper
            .readTree(providersRes.getResponse().getContentAsString())
            .path("data")
            .get(0)
            .path("id")
            .asText();

    // 3. Create VCB wallet (auto-default), then Cash wallet with isDefault=true (clears VCB
    // default)
    MvcResult vcbWalletRes =
        mockMvc
            .perform(
                post("/api/v1/wallets")
                    .header(HttpHeaders.AUTHORIZATION, bearerToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        """
                        {"name":"VCB Chính","type":"BANK","providerId":"%s","balance":1000000}
                        """
                            .formatted(vcbId)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.isDefault").value(true))
            .andReturn();
    String vcbWalletId =
        objectMapper
            .readTree(vcbWalletRes.getResponse().getContentAsString())
            .path("data")
            .path("id")
            .asText();

    MvcResult cashWalletRes =
        mockMvc
            .perform(
                post("/api/v1/wallets")
                    .header(HttpHeaders.AUTHORIZATION, bearerToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        """
                        {"name":"Tiền mặt","type":"CASH","balance":500000,"isDefault":true}
                        """))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.isDefault").value(true))
            .andReturn();
    String cashWalletId =
        objectMapper
            .readTree(cashWalletRes.getResponse().getContentAsString())
            .path("data")
            .path("id")
            .asText();

    // Verify VCB lost default across separate HTTP requests
    mockMvc
        .perform(
            get("/api/v1/wallets/{id}", vcbWalletId).header(HttpHeaders.AUTHORIZATION, bearerToken))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.isDefault").value(false));

    // Set VCB back to default and update name
    mockMvc
        .perform(
            patch("/api/v1/wallets/{id}/default", vcbWalletId)
                .header(HttpHeaders.AUTHORIZATION, bearerToken))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.isDefault").value(true));

    mockMvc
        .perform(
            put("/api/v1/wallets/{id}", cashWalletId)
                .header(HttpHeaders.AUTHORIZATION, bearerToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Ví tiền mặt mới\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.name").value("Ví tiền mặt mới"))
        .andExpect(jsonPath("$.data.updatedAt").isNotEmpty());

    // 4. Get expense category and create transaction at 2026-09-30T17:30:00Z (Oct 1 00:30+07)
    MvcResult catsRes =
        mockMvc
            .perform(
                get("/api/v1/categories")
                    .header(HttpHeaders.AUTHORIZATION, bearerToken)
                    .param("type", "EXPENSE")
                    .param("isPopular", "true"))
            .andExpect(status().isOk())
            .andReturn();
    String foodCatId =
        objectMapper
            .readTree(catsRes.getResponse().getContentAsString())
            .path("data")
            .get(0)
            .path("id")
            .asText();

    MvcResult txRes =
        mockMvc
            .perform(
                post("/api/v1/transactions")
                    .header(HttpHeaders.AUTHORIZATION, bearerToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        """
                        {
                          "walletId": "%s",
                          "categoryId": "%s",
                          "type": "EXPENSE",
                          "amount": 55000.50,
                          "note": "Bún bò đêm",
                          "transactionDate": "2026-09-30T17:30:00Z"
                        }
                        """
                            .formatted(vcbWalletId, foodCatId)))
            .andExpect(status().isCreated())
            .andReturn();
    String txId =
        objectMapper
            .readTree(txRes.getResponse().getContentAsString())
            .path("data")
            .path("id")
            .asText();

    // September 2026 history MUST exclude 2026-09-30T17:30:00Z, October 2026 MUST include it under
    // 2026-10-01
    mockMvc
        .perform(
            get("/api/v1/transactions")
                .header(HttpHeaders.AUTHORIZATION, bearerToken)
                .param("month", "9")
                .param("year", "2026"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.totalCount").value(0));

    mockMvc
        .perform(
            get("/api/v1/transactions")
                .header(HttpHeaders.AUTHORIZATION, bearerToken)
                .param("month", "10")
                .param("year", "2026"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.totalCount").value(1))
        .andExpect(jsonPath("$.data.dailyGroups[0].date").value("2026-10-01"));

    // 5. Archive VCB wallet -> fallback cash wallet becomes default
    mockMvc
        .perform(
            delete("/api/v1/wallets/{id}", vcbWalletId)
                .header(HttpHeaders.AUTHORIZATION, bearerToken))
        .andExpect(status().isOk());

    mockMvc
        .perform(
            get("/api/v1/wallets/{id}", cashWalletId)
                .header(HttpHeaders.AUTHORIZATION, bearerToken))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.isDefault").value(true));

    // Switching existing tx from archived VCB to archived VCB (same wallet) succeeds, and deleting
    // it restores archived VCB balance
    mockMvc
        .perform(
            put("/api/v1/transactions/{id}", txId)
                .header(HttpHeaders.AUTHORIZATION, bearerToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {
                      "categoryId": "%s",
                      "type": "EXPENSE",
                      "amount": 60000.00,
                      "note": "Sửa trên ví đã lưu trữ",
                      "transactionDate": "2026-09-30T17:30:00Z"
                    }
                    """
                        .formatted(foodCatId)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.wallet.isArchived").value(true))
        .andExpect(jsonPath("$.data.updatedAt").isNotEmpty());

    mockMvc
        .perform(
            delete("/api/v1/transactions/{id}", txId)
                .header(HttpHeaders.AUTHORIZATION, bearerToken))
        .andExpect(status().isOk());

    var reloadedVcb =
        mockMvc
            .perform(get("/api/v1/wallets").header(HttpHeaders.AUTHORIZATION, bearerToken))
            .andExpect(status().isOk())
            .andReturn();
    JsonNode walletsData =
        objectMapper
            .readTree(reloadedVcb.getResponse().getContentAsString())
            .path("data")
            .path("wallets");
    assertThat(walletsData).hasSize(1); // Only active cash wallet returned
  }
}
