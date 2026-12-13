package com.ninepaws.backend.dtos.splitbill;

import com.ninepaws.backend.enums.ParticipantPaymentStatus;
import com.ninepaws.backend.enums.SplitBillStatus;
import com.ninepaws.backend.enums.SplitMethod;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record PublicSplitBillResponse(
    String title,
    String tag,
    BigDecimal totalAmount,
    SplitMethod splitMethod,
    Instant eventDate,
    String locationName,
    String locationAddress,
    Double latitude,
    Double longitude,
    SplitBillStatus status,
    String vietqrBankBin,
    String vietqrBankName,
    String vietqrAccountNo,
    String vietqrAccountName,
    String vietqrTransferMessage,
    BigDecimal totalToCollect,
    BigDecimal collectedAmount,
    BigDecimal remainingToCollect,
    int paidFriendsCount,
    int totalFriendsCount,
    BigDecimal progressPercent,
    List<PublicParticipant> participants,
    List<SplitBillItemResponse> items) {

  public record PublicParticipant(
      UUID id,
      String name,
      String avatarUrl,
      boolean isHost,
      BigDecimal amountOwed,
      String customNote,
      ParticipantPaymentStatus paymentStatus,
      Instant paidAt,
      String vietqrPayload) {}
}
