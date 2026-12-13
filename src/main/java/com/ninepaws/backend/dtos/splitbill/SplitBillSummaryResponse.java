package com.ninepaws.backend.dtos.splitbill;

import com.ninepaws.backend.enums.SplitBillStatus;
import com.ninepaws.backend.enums.SplitMethod;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record SplitBillSummaryResponse(
    UUID id,
    String title,
    String tag,
    BigDecimal totalAmount,
    SplitMethod splitMethod,
    Instant eventDate,
    String locationName,
    SplitBillStatus status,
    String shareToken,
    BigDecimal totalToCollect,
    BigDecimal collectedAmount,
    BigDecimal remainingToCollect,
    int paidFriendsCount,
    int totalFriendsCount,
    BigDecimal progressPercent,
    Instant createdAt) {}
