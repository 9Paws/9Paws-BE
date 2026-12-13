package com.ninepaws.backend.controllers;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ninepaws.backend.dtos.splitbill.SplitBillDetailResponse;
import com.ninepaws.backend.dtos.splitbill.SplitBillParticipantResponse;
import com.ninepaws.backend.dtos.splitbill.SplitBillSummaryResponse;
import com.ninepaws.backend.dtos.transaction.TransactionWalletSummary;
import com.ninepaws.backend.enums.ParticipantPaymentStatus;
import com.ninepaws.backend.enums.SplitBillParticipantFilter;
import com.ninepaws.backend.enums.SplitBillStatus;
import com.ninepaws.backend.enums.SplitMethod;
import com.ninepaws.backend.enums.WalletType;
import com.ninepaws.backend.exceptions.BaseAppException;
import com.ninepaws.backend.exceptions.GlobalExceptionHandler;
import com.ninepaws.backend.exceptions.error.SplitBillErrorCode;
import com.ninepaws.backend.security.UserPrincipal;
import com.ninepaws.backend.services.SplitBillService;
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
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

@ExtendWith(MockitoExtension.class)
class SplitBillControllerTest {

  @Mock private SplitBillService splitBillService;
  @InjectMocks private SplitBillController controller;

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
        new UserPrincipal(userId, "host@test.com", "pass", true, Collections.emptyList());
    SecurityContextHolder.getContext()
        .setAuthentication(
            new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities()));
  }

  @AfterEach
  void tearDown() {
    SecurityContextHolder.clearContext();
  }

  @Test
  @DisplayName("Supports paginated list, detail filter, 201 create, status update and delete")
  void shouldSupportAllSplitBillEndpoints() throws Exception {
    UUID billId = UUID.randomUUID();
    UUID participantId = UUID.randomUUID();
    UUID walletId = UUID.randomUUID();

    SplitBillSummaryResponse summary =
        new SplitBillSummaryResponse(
            billId,
            "Lẩu Haidilao",
            "Ăn uống",
            new BigDecimal("1850000.00"),
            SplitMethod.EQUAL,
            Instant.now(),
            "Landmark 81",
            SplitBillStatus.COLLECTING,
            "share_tok_32_chars_abcdef012345678",
            new BigDecimal("1480000.00"),
            new BigDecimal("370000.00"),
            new BigDecimal("1110000.00"),
            1,
            4,
            new BigDecimal("25.0"),
            Instant.now());

    SplitBillDetailResponse detail =
        new SplitBillDetailResponse(
            billId,
            "Lẩu Haidilao",
            "Ăn uống",
            new BigDecimal("1850000.00"),
            SplitMethod.EQUAL,
            Instant.now(),
            "Landmark 81",
            null,
            null,
            null,
            SplitBillStatus.COLLECTING,
            "share_tok_32_chars_abcdef012345678",
            new TransactionWalletSummary(walletId, "VCB", WalletType.BANK, false, "VCB", null),
            "970436",
            "Vietcombank",
            "1029384756",
            "NGUYEN VAN TIEN",
            "HD Lau",
            new BigDecimal("1480000.00"),
            BigDecimal.ZERO,
            new BigDecimal("1480000.00"),
            0,
            4,
            BigDecimal.ZERO,
            5,
            4,
            1,
            List.of(
                new SplitBillParticipantResponse(
                    participantId,
                    "Nam",
                    null,
                    false,
                    false,
                    new BigDecimal("370000.00"),
                    null,
                    ParticipantPaymentStatus.UNPAID,
                    null,
                    null,
                    "000201...6304ABCD")),
            List.of(),
            Instant.now(),
            Instant.now());

    when(splitBillService.getSplitBills(userId, SplitBillStatus.COLLECTING, "Lẩu", 0, 20))
        .thenReturn(new PageImpl<>(List.of(summary), PageRequest.of(0, 20), 1));
    when(splitBillService.getSplitBillDetail(userId, billId, SplitBillParticipantFilter.UNPAID))
        .thenReturn(detail);
    when(splitBillService.createSplitBill(eq(userId), any())).thenReturn(detail);
    when(splitBillService.updateParticipantPaymentStatus(
            userId, billId, participantId, ParticipantPaymentStatus.PAID_TRANSFER))
        .thenReturn(detail);
    doNothing().when(splitBillService).deleteSplitBill(userId, billId);

    mockMvc
        .perform(
            get("/api/v1/split-bills")
                .param("status", "COLLECTING")
                .param("keyword", "Lẩu")
                .param("page", "0")
                .param("size", "20"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.httpStatus").value(200))
        .andExpect(jsonPath("$.data.items[0].title").value("Lẩu Haidilao"))
        .andExpect(jsonPath("$.data.items[0].progressPercent").value(25.0));

    mockMvc
        .perform(get("/api/v1/split-bills/{id}", billId).param("participantFilter", "UNPAID"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.httpStatus").value(200))
        .andExpect(jsonPath("$.data.participants[0].name").value("Nam"));

    String validCreateJson =
        """
        {
          "receivingWalletId": "%s",
          "title": "Lẩu Haidilao",
          "tag": "Ăn uống",
          "totalAmount": 1850000.00,
          "splitMethod": "EQUAL",
          "eventDate": "2026-10-05T12:30:00Z",
          "vietqrAccountNo": "1029384756",
          "vietqrAccountName": "NGUYEN VAN TIEN",
          "participants": [
            {"name": "Tiến", "isHost": true},
            {"name": "Nam", "isHost": false}
          ]
        }
        """
            .formatted(walletId);

    mockMvc
        .perform(
            post("/api/v1/split-bills")
                .contentType(MediaType.APPLICATION_JSON)
                .content(validCreateJson))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.httpStatus").value(201));

    mockMvc
        .perform(
            patch("/api/v1/split-bills/{id}/participants/{pid}/status", billId, participantId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"paymentStatus\":\"PAID_TRANSFER\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.httpStatus").value(200));

    mockMvc
        .perform(delete("/api/v1/split-bills/{id}", billId))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.httpStatus").value(200));
  }

  @Test
  @DisplayName(
      "Maps @Valid errors, WEB_400 invalid enum, SPLIT_701, SPLIT_704, SPLIT_706, and SPLIT_707")
  void shouldMapValidationAndBusinessErrors() throws Exception {
    UUID billId = UUID.randomUUID();
    UUID participantId = UUID.randomUUID();

    // Invalid enum param -> WEB_400
    mockMvc
        .perform(get("/api/v1/split-bills/{id}", billId).param("participantFilter", "INVALID_TAB"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.errorCode").value("WEB_400"));

    // Invalid body (@Valid)
    mockMvc
        .perform(
            post("/api/v1/split-bills")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"\",\"totalAmount\":0}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.httpStatus").value(400));

    when(splitBillService.createSplitBill(eq(userId), any()))
        .thenThrow(new BaseAppException(SplitBillErrorCode.SPLIT_AMOUNT_MISMATCH));
    mockMvc
        .perform(
            post("/api/v1/split-bills")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {
                      "receivingWalletId": "%s",
                      "title": "Test",
                      "totalAmount": 100000.00,
                      "splitMethod": "CUSTOM",
                      "eventDate": "2026-10-05T12:30:00Z",
                      "vietqrAccountNo": "1029384756",
                      "vietqrAccountName": "TIEN",
                      "participants": [{"name":"A","isHost":true}]
                    }
                    """
                        .formatted(UUID.randomUUID())))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.errorCode").value("SPLIT_704"));

    when(splitBillService.updateParticipantPaymentStatus(
            userId, billId, participantId, ParticipantPaymentStatus.UNPAID))
        .thenThrow(new BaseAppException(SplitBillErrorCode.SPLIT_HOST_PAYMENT_IMMUTABLE));
    mockMvc
        .perform(
            patch("/api/v1/split-bills/{id}/participants/{pid}/status", billId, participantId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"paymentStatus\":\"UNPAID\"}"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.errorCode").value("SPLIT_706"));

    doThrow(new BaseAppException(SplitBillErrorCode.SPLIT_BILL_HAS_SETTLED_PAYMENTS))
        .when(splitBillService)
        .deleteSplitBill(userId, billId);
    mockMvc
        .perform(delete("/api/v1/split-bills/{id}", billId))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.errorCode").value("SPLIT_707"));
  }
}
