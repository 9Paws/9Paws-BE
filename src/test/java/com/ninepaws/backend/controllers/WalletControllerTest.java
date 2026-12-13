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

import com.ninepaws.backend.dtos.provider.ProviderResponse;
import com.ninepaws.backend.dtos.wallet.WalletListResponse;
import com.ninepaws.backend.dtos.wallet.WalletResponse;
import com.ninepaws.backend.enums.ProviderType;
import com.ninepaws.backend.enums.WalletType;
import com.ninepaws.backend.exceptions.BaseAppException;
import com.ninepaws.backend.exceptions.GlobalExceptionHandler;
import com.ninepaws.backend.exceptions.error.WalletErrorCode;
import com.ninepaws.backend.security.UserPrincipal;
import com.ninepaws.backend.services.WalletService;
import java.math.BigDecimal;
import java.time.Instant;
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
class WalletControllerTest {

  @Mock private WalletService walletService;

  @InjectMocks private WalletController walletController;

  private MockMvc mockMvc;
  private UUID userId;

  @BeforeEach
  void setUp() {
    mockMvc =
        MockMvcBuilders.standaloneSetup(walletController)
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
  @DisplayName("GET /api/v1/wallets returns 200 OK with totalBalance and wallet list")
  void shouldGetWallets() throws Exception {
    UUID walletId = UUID.randomUUID();
    ProviderResponse vcb =
        new ProviderResponse(
            UUID.randomUUID(),
            "VCB",
            "970436",
            "Vietcombank",
            "VCB Full",
            ProviderType.BANK,
            null,
            true);
    WalletResponse wallet =
        new WalletResponse(
            walletId,
            "Tài khoản chính",
            WalletType.BANK,
            new BigDecimal("10250000.00"),
            true,
            null,
            null,
            null,
            null,
            false,
            vcb,
            Instant.now(),
            Instant.now());
    when(walletService.getWallets(userId, null))
        .thenReturn(new WalletListResponse(new BigDecimal("10250000.00"), 1, List.of(wallet)));

    mockMvc
        .perform(get("/api/v1/wallets"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.httpStatus").value(200))
        .andExpect(jsonPath("$.data.totalBalance").value(10250000.00))
        .andExpect(jsonPath("$.data.totalCount").value(1))
        .andExpect(jsonPath("$.data.wallets[0].provider.shortName").value("Vietcombank"));
  }

  @Test
  @DisplayName("POST /api/v1/wallets returns 201 Created and rejects invalid DTO with 400")
  void shouldCreateWalletAndValidatePayload() throws Exception {
    UUID walletId = UUID.randomUUID();
    WalletResponse created =
        new WalletResponse(
            walletId,
            "Tiền mặt",
            WalletType.CASH,
            new BigDecimal("1000000.00"),
            true,
            null,
            null,
            null,
            null,
            false,
            null,
            Instant.now(),
            Instant.now());
    when(walletService.createWallet(eq(userId), any())).thenReturn(created);

    mockMvc
        .perform(
            post("/api/v1/wallets")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Tiền mặt\",\"type\":\"CASH\",\"balance\":1000000}"))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.httpStatus").value(201))
        .andExpect(jsonPath("$.data.name").value("Tiền mặt"));

    mockMvc
        .perform(
            post("/api/v1/wallets")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"\",\"type\":\"CASH\",\"balance\":-50}"))
        .andExpect(status().isBadRequest());

    mockMvc
        .perform(
            post("/api/v1/wallets")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Ví lẻ\",\"type\":\"CASH\",\"balance\":100.005}"))
        .andExpect(status().isBadRequest());
  }

  @Test
  @DisplayName("GET/PUT/PATCH/DELETE wallet endpoints handle success and 409 WALLET_ARCHIVED")
  void shouldHandleWalletMutationsAndConflictErrors() throws Exception {
    UUID walletId = UUID.randomUUID();
    WalletResponse wallet =
        new WalletResponse(
            walletId,
            "Ví cập nhật",
            WalletType.CASH,
            new BigDecimal("500000.00"),
            true,
            null,
            null,
            null,
            null,
            false,
            null,
            Instant.now(),
            Instant.now());

    when(walletService.getWalletById(userId, walletId)).thenReturn(wallet);
    when(walletService.updateWallet(eq(userId), eq(walletId), any())).thenReturn(wallet);
    when(walletService.setDefaultWallet(userId, walletId))
        .thenThrow(new BaseAppException(WalletErrorCode.WALLET_ARCHIVED));
    doNothing().when(walletService).archiveWallet(userId, walletId);

    mockMvc.perform(get("/api/v1/wallets/{id}", walletId)).andExpect(status().isOk());
    mockMvc
        .perform(
            put("/api/v1/wallets/{id}", walletId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Ví cập nhật\"}"))
        .andExpect(status().isOk());
    mockMvc
        .perform(patch("/api/v1/wallets/{id}/default", walletId))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.errorCode").value("WALLET_204"));
    mockMvc.perform(delete("/api/v1/wallets/{id}", walletId)).andExpect(status().isOk());
  }
}
