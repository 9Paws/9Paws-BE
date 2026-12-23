package com.ninepaws.backend.controllers;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ninepaws.backend.dtos.splitbill.PublicSplitBillResponse;
import com.ninepaws.backend.dtos.splitbill.PublicSplitBillResponse.PublicParticipant;
import com.ninepaws.backend.enums.ParticipantPaymentStatus;
import com.ninepaws.backend.enums.SplitBillStatus;
import com.ninepaws.backend.enums.SplitMethod;
import com.ninepaws.backend.exceptions.BaseAppException;
import com.ninepaws.backend.exceptions.GlobalExceptionHandler;
import com.ninepaws.backend.exceptions.error.SplitBillErrorCode;
import com.ninepaws.backend.services.SplitBillService;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

@ExtendWith(MockitoExtension.class)
class PublicSplitBillControllerTest {

  @Mock private SplitBillService splitBillService;
  @InjectMocks private PublicSplitBillController controller;

  private MockMvc mockMvc;

  @BeforeEach
  void setUp() {
    SecurityContextHolder.clearContext();
    mockMvc =
        MockMvcBuilders.standaloneSetup(controller)
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();
  }

  @Test
  @DisplayName(
      "Serves sanitized public split bill view without authentication and returns 404 SPLIT_701 when unknown")
  void shouldServePublicSplitBillWithoutSensitiveFields() throws Exception {
    PublicSplitBillResponse response =
        new PublicSplitBillResponse(
            "Lẩu Haidilao cuối tuần",
            "Ăn uống",
            new BigDecimal("1000000.00"),
            SplitMethod.EQUAL,
            Instant.now(),
            "Landmark 81",
            null,
            null,
            null,
            SplitBillStatus.COLLECTING,
            "970436",
            "Vietcombank",
            "1029384756",
            "NGUYEN VAN TIEN",
            "HD Lau",
            new BigDecimal("666666.00"),
            BigDecimal.ZERO,
            new BigDecimal("666666.00"),
            0,
            2,
            BigDecimal.ZERO,
            List.of(
                new PublicParticipant(
                    UUID.randomUUID(),
                    "Tiến",
                    null,
                    true,
                    new BigDecimal("333334.00"),
                    null,
                    ParticipantPaymentStatus.PAID_BY_HOST,
                    Instant.now(),
                    null),
                new PublicParticipant(
                    UUID.randomUUID(),
                    "Nam",
                    null,
                    false,
                    new BigDecimal("333333.00"),
                    null,
                    ParticipantPaymentStatus.UNPAID,
                    null,
                    "000201010212...6304ABCD")),
            List.of());

    when(splitBillService.getPublicSplitBill("public_tok_123")).thenReturn(response);
    when(splitBillService.getPublicSplitBill("unknown"))
        .thenThrow(new BaseAppException(SplitBillErrorCode.SPLIT_BILL_NOT_FOUND));

    mockMvc
        .perform(get("/api/v1/public/split-bills/public_tok_123"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.httpStatus").value(200))
        .andExpect(jsonPath("$.data.title").value("Lẩu Haidilao cuối tuần"))
        .andExpect(jsonPath("$.data.vietqrBankBin").value("970436"))
        .andExpect(
            jsonPath("$.data.participants[1].vietqrPayload").value("000201010212...6304ABCD"))
        .andExpect(jsonPath("$.data.receivingWallet").doesNotExist())
        .andExpect(jsonPath("$.data.receivingWalletId").doesNotExist())
        .andExpect(jsonPath("$.data.userId").doesNotExist())
        .andExpect(jsonPath("$.data.participants[0].transactionId").doesNotExist());

    mockMvc
        .perform(get("/api/v1/public/split-bills/unknown"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.errorCode").value("SPLIT_701"));
  }

  @Test
  @DisplayName(
      "POST confirm-transfer returns PENDING_CONFIRMATION (200) and maps 404 SPLIT_701 / 409 SPLIT_711")
  void shouldSupportPublicConfirmTransferEndpoint() throws Exception {
    UUID friendId = UUID.randomUUID();
    PublicSplitBillResponse pendingResponse =
        new PublicSplitBillResponse(
            "Lẩu Haidilao cuối tuần",
            "Ăn uống",
            new BigDecimal("1000000.00"),
            SplitMethod.EQUAL,
            Instant.now(),
            "Landmark 81",
            null,
            null,
            null,
            SplitBillStatus.COLLECTING,
            "970436",
            "Vietcombank",
            "1029384756",
            "NGUYEN VAN TIEN",
            "HD Lau",
            new BigDecimal("500000.00"),
            BigDecimal.ZERO,
            new BigDecimal("500000.00"),
            0,
            1,
            BigDecimal.ZERO,
            List.of(
                new PublicParticipant(
                    UUID.randomUUID(),
                    "Tiến",
                    null,
                    true,
                    new BigDecimal("500000.00"),
                    null,
                    ParticipantPaymentStatus.PAID_BY_HOST,
                    Instant.now(),
                    null),
                new PublicParticipant(
                    friendId,
                    "Nam",
                    null,
                    false,
                    new BigDecimal("500000.00"),
                    null,
                    ParticipantPaymentStatus.PENDING_CONFIRMATION,
                    null,
                    "000201010212...6304ABCD")),
            List.of());

    when(splitBillService.confirmPublicTransfer("public_tok_123", friendId))
        .thenReturn(pendingResponse);
    when(splitBillService.confirmPublicTransfer("unknown", friendId))
        .thenThrow(new BaseAppException(SplitBillErrorCode.SPLIT_BILL_NOT_FOUND));
    UUID alreadyPaidId = UUID.randomUUID();
    when(splitBillService.confirmPublicTransfer("public_tok_123", alreadyPaidId))
        .thenThrow(new BaseAppException(SplitBillErrorCode.SPLIT_PARTICIPANT_ALREADY_PAID));

    mockMvc
        .perform(
            post(
                "/api/v1/public/split-bills/{shareToken}/participants/{participantId}/confirm-transfer",
                "public_tok_123",
                friendId))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.httpStatus").value(200))
        .andExpect(jsonPath("$.data.participants[1].paymentStatus").value("PENDING_CONFIRMATION"))
        .andExpect(
            jsonPath("$.data.participants[1].vietqrPayload").value("000201010212...6304ABCD"));

    mockMvc
        .perform(
            post(
                "/api/v1/public/split-bills/{shareToken}/participants/{participantId}/confirm-transfer",
                "unknown",
                friendId))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.errorCode").value("SPLIT_701"));

    mockMvc
        .perform(
            post(
                "/api/v1/public/split-bills/{shareToken}/participants/{participantId}/confirm-transfer",
                "public_tok_123",
                alreadyPaidId))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.errorCode").value("SPLIT_711"));
  }
}
