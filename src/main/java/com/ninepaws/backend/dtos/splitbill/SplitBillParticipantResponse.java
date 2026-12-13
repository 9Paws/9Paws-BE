package com.ninepaws.backend.dtos.splitbill;

import com.ninepaws.backend.enums.ParticipantPaymentStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record SplitBillParticipantResponse(
    UUID id,
    String name,
    String avatarUrl,
    boolean isHost,
    boolean isAutoBalanced,
    BigDecimal amountOwed,
    String customNote,
    ParticipantPaymentStatus paymentStatus,
    Instant paidAt,
    UUID transactionId,
    String vietqrPayload) {}
