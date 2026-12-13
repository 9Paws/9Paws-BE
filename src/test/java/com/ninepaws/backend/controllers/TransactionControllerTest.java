package com.ninepaws.backend.controllers;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ninepaws.backend.dtos.transaction.DailyTransactionGroupResponse;
import com.ninepaws.backend.dtos.transaction.MonthlyTransactionHistoryResponse;
import com.ninepaws.backend.dtos.transaction.TransactionCategorySummary;
import com.ninepaws.backend.dtos.transaction.TransactionResponse;
import com.ninepaws.backend.dtos.transaction.TransactionWalletSummary;
import com.ninepaws.backend.enums.TransactionSource;
import com.ninepaws.backend.enums.TransactionType;
import com.ninepaws.backend.enums.WalletType;
import com.ninepaws.backend.exceptions.BaseAppException;
import com.ninepaws.backend.exceptions.GlobalExceptionHandler;
import com.ninepaws.backend.exceptions.error.TransactionErrorCode;
import com.ninepaws.backend.exceptions.error.WalletErrorCode;
import com.ninepaws.backend.security.UserPrincipal;
import com.ninepaws.backend.services.TransactionService;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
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
class TransactionControllerTest {

  @Mock private TransactionService transactionService;

  @InjectMocks private TransactionController transactionController;

  private MockMvc mockMvc;
  private UUID userId;

  @BeforeEach
  void setUp() {
    mockMvc =
        MockMvcBuilders.standaloneSetup(transactionController)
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
  @DisplayName("GET /api/v1/transactions returns daily-grouped monthly history")
  void shouldReturnMonthlyHistory() throws Exception {
    UUID txId = UUID.randomUUID();
    TransactionResponse tx = sampleResponse(txId);
    MonthlyTransactionHistoryResponse history =
        new MonthlyTransactionHistoryResponse(
            10,
            2026,
            1,
            new BigDecimal("65000.00"),
            BigDecimal.ZERO,
            List.of(
                new DailyTransactionGroupResponse(
                    LocalDate.of(2026, 10, 5),
                    new BigDecimal("65000.00"),
                    BigDecimal.ZERO,
                    List.of(tx))));
    when(transactionService.getMonthlyHistory(userId, 10, 2026, null, null, null, null))
        .thenReturn(history);

    mockMvc
        .perform(get("/api/v1/transactions").param("month", "10").param("year", "2026"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.totalCount").value(1))
        .andExpect(jsonPath("$.data.dailyGroups[0].transactions[0].note").value("Phở bò"));
  }

  @Test
  @DisplayName("POST /api/v1/transactions returns 201 Created and rejects amount <= 0 with 400")
  void shouldCreateTransactionAndValidatePayload() throws Exception {
    UUID walletId = UUID.randomUUID();
    UUID catId = UUID.randomUUID();
    TransactionResponse tx = sampleResponse(UUID.randomUUID());
    when(transactionService.createManualTransaction(eq(userId), any())).thenReturn(tx);

    mockMvc
        .perform(
            post("/api/v1/transactions")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {
                      "walletId": "%s",
                      "categoryId": "%s",
                      "type": "EXPENSE",
                      "amount": 65000,
                      "note": "Phở bò"
                    }
                    """
                        .formatted(walletId, catId)))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.httpStatus").value(201));

    mockMvc
        .perform(
            post("/api/v1/transactions")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {
                      "walletId": "%s",
                      "categoryId": "%s",
                      "type": "EXPENSE",
                      "amount": 0
                    }
                    """
                        .formatted(walletId, catId)))
        .andExpect(status().isBadRequest());

    mockMvc
        .perform(
            post("/api/v1/transactions")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {
                      "walletId": "%s",
                      "categoryId": "%s",
                      "type": "EXPENSE",
                      "amount": 100.005
                    }
                    """
                        .formatted(walletId, catId)))
        .andExpect(status().isBadRequest());
  }

  @Test
  @DisplayName("GET/PUT/PATCH/DELETE handle happy paths and 409 conflicts (TX_403 & WALLET_204)")
  void shouldHandleMutationEndpointsAndConflicts() throws Exception {
    UUID txId = UUID.randomUUID();
    UUID catId = UUID.randomUUID();
    TransactionResponse tx = sampleResponse(txId);

    when(transactionService.getTransactionById(userId, txId)).thenReturn(tx);
    when(transactionService.updateTransaction(eq(userId), eq(txId), any()))
        .thenThrow(new BaseAppException(WalletErrorCode.WALLET_ARCHIVED));
    when(transactionService.quickChangeCategory(eq(userId), eq(txId), any())).thenReturn(tx);
    doThrow(new BaseAppException(TransactionErrorCode.SPLIT_BILL_SETTLEMENT_IMMUTABLE))
        .when(transactionService)
        .deleteTransaction(userId, txId);

    mockMvc.perform(get("/api/v1/transactions/{id}", txId)).andExpect(status().isOk());

    mockMvc
        .perform(
            put("/api/v1/transactions/{id}", txId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {
                      "categoryId": "%s",
                      "type": "EXPENSE",
                      "amount": 70000,
                      "transactionDate": "2026-10-05T05:00:00Z"
                    }
                    """
                        .formatted(catId)))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.errorCode").value("WALLET_204"));

    mockMvc
        .perform(
            patch("/api/v1/transactions/{id}/category", txId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"categoryId\":\"%s\"}".formatted(catId)))
        .andExpect(status().isOk());

    mockMvc
        .perform(delete("/api/v1/transactions/{id}", txId))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.errorCode").value("TX_403"));
  }

  private TransactionResponse sampleResponse(UUID txId) {
    return new TransactionResponse(
        txId,
        TransactionType.EXPENSE,
        new BigDecimal("65000.00"),
        "Phở bò",
        Instant.parse("2026-10-05T01:15:00Z"),
        TransactionSource.MANUAL,
        new TransactionWalletSummary(
            UUID.randomUUID(), "Vietcombank", WalletType.BANK, false, "Vietcombank", null),
        new TransactionCategorySummary(
            UUID.randomUUID(), "Ẩm thực", TransactionType.EXPENSE, "Utensils", "#FF6B35"),
        Instant.now(),
        Instant.now());
  }
}
