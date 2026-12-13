package com.ninepaws.backend.controllers;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ninepaws.backend.dtos.recurring.RecurringTransactionResponse;
import com.ninepaws.backend.dtos.transaction.TransactionCategorySummary;
import com.ninepaws.backend.dtos.transaction.TransactionWalletSummary;
import com.ninepaws.backend.enums.RecurringFrequency;
import com.ninepaws.backend.enums.TransactionType;
import com.ninepaws.backend.enums.WalletType;
import com.ninepaws.backend.exceptions.BaseAppException;
import com.ninepaws.backend.exceptions.GlobalExceptionHandler;
import com.ninepaws.backend.exceptions.error.RecurringErrorCode;
import com.ninepaws.backend.security.UserPrincipal;
import com.ninepaws.backend.services.RecurringTransactionService;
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
class RecurringTransactionControllerTest {

  @Mock private RecurringTransactionService recurringTransactionService;
  @InjectMocks private RecurringTransactionController controller;

  private MockMvc mockMvc;
  private UUID userId;

  @BeforeEach
  void setUp() {
    mockMvc =
        MockMvcBuilders.standaloneSetup(controller)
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
  @DisplayName("CRUD + toggle endpoints on /api/v1/recurring-transactions return proper envelopes")
  void shouldSupportFullRecurringCrudAndToggle() throws Exception {
    UUID id = UUID.randomUUID();
    UUID walletId = UUID.randomUUID();
    UUID catId = UUID.randomUUID();
    RecurringTransactionResponse sample = sampleResponse(id, walletId, catId);

    when(recurringTransactionService.getRecurringTransactions(userId, true))
        .thenReturn(List.of(sample));
    when(recurringTransactionService.getRecurringTransactionById(userId, id)).thenReturn(sample);
    when(recurringTransactionService.createRecurringTransaction(eq(userId), any()))
        .thenReturn(sample);
    when(recurringTransactionService.updateRecurringTransaction(eq(userId), eq(id), any()))
        .thenReturn(sample);
    when(recurringTransactionService.toggleRecurringTransaction(userId, id, false))
        .thenReturn(sample);
    doNothing().when(recurringTransactionService).deleteRecurringTransaction(userId, id);

    mockMvc
        .perform(get("/api/v1/recurring-transactions").param("isActive", "true"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.httpStatus").value(200))
        .andExpect(jsonPath("$.data[0].title").value("Tiền Wifi"));

    mockMvc
        .perform(get("/api/v1/recurring-transactions/{id}", id))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.httpStatus").value(200));

    String validPayload =
        """
        {
          "walletId": "%s",
          "categoryId": "%s",
          "title": "Tiền Wifi",
          "type": "EXPENSE",
          "estimatedAmount": 250000.00,
          "frequency": "MONTHLY",
          "dayOfPeriod": 15,
          "startDate": "2026-10-01"
        }
        """
            .formatted(walletId, catId);

    mockMvc
        .perform(
            post("/api/v1/recurring-transactions")
                .contentType(MediaType.APPLICATION_JSON)
                .content(validPayload))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.httpStatus").value(201));

    mockMvc
        .perform(
            put("/api/v1/recurring-transactions/{id}", id)
                .contentType(MediaType.APPLICATION_JSON)
                .content(validPayload))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.httpStatus").value(200));

    mockMvc
        .perform(
            patch("/api/v1/recurring-transactions/{id}/toggle", id)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"isActive\": false}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.httpStatus").value(200));

    mockMvc
        .perform(delete("/api/v1/recurring-transactions/{id}", id))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.httpStatus").value(200));
  }

  @Test
  @DisplayName("Validates @Valid payload bounds and maps domain 404 REC_601")
  void shouldValidateAndMapErrors() throws Exception {
    mockMvc
        .perform(
            post("/api/v1/recurring-transactions")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\": \"\", \"estimatedAmount\": 0}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.httpStatus").value(400));

    UUID missingId = UUID.randomUUID();
    when(recurringTransactionService.getRecurringTransactionById(userId, missingId))
        .thenThrow(new BaseAppException(RecurringErrorCode.RECURRING_NOT_FOUND));

    mockMvc
        .perform(get("/api/v1/recurring-transactions/{id}", missingId))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.errorCode").value("REC_601"));
  }

  private RecurringTransactionResponse sampleResponse(UUID id, UUID walletId, UUID catId) {
    return new RecurringTransactionResponse(
        id,
        "Tiền Wifi",
        TransactionType.EXPENSE,
        new BigDecimal("250000.00"),
        RecurringFrequency.MONTHLY,
        15,
        LocalDate.of(2026, 10, 1),
        null,
        LocalDate.of(2026, 10, 15),
        true,
        new TransactionWalletSummary(walletId, "VCB", WalletType.BANK, false, "VCB", null),
        new TransactionCategorySummary(catId, "Hóa đơn", TransactionType.EXPENSE, "Zap", "#6366F1"),
        Instant.now(),
        Instant.now());
  }
}
