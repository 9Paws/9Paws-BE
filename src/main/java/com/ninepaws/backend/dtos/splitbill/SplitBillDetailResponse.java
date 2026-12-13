package com.ninepaws.backend.dtos.splitbill;

import com.ninepaws.backend.dtos.transaction.TransactionWalletSummary;
import com.ninepaws.backend.enums.SplitBillStatus;
import com.ninepaws.backend.enums.SplitMethod;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record SplitBillDetailResponse(
    UUID id,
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
    String shareToken,
    TransactionWalletSummary receivingWallet,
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
    int allCount,
    int unpaidCount,
    int paidCount,
    List<SplitBillParticipantResponse> participants,
    List<SplitBillItemResponse> items,
    Instant createdAt,
    Instant updatedAt) {}
