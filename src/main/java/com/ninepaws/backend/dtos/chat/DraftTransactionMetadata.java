package com.ninepaws.backend.dtos.chat;

import com.ninepaws.backend.enums.TransactionType;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record DraftTransactionMetadata(
    String draftStatus,
    TransactionType type,
    BigDecimal amount,
    String note,
    UUID categoryId,
    String categoryName,
    String categoryIconUrl,
    String categoryColorCode,
    UUID walletId,
    String walletName,
    Instant transactionDate,
    BigDecimal walletBalanceAfter) {}
