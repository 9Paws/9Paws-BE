package com.ninepaws.backend.dtos.transaction;

import com.ninepaws.backend.entities.Transaction;
import com.ninepaws.backend.enums.TransactionSource;
import com.ninepaws.backend.enums.TransactionType;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record TransactionResponse(
    UUID id,
    TransactionType type,
    BigDecimal amount,
    String note,
    Instant transactionDate,
    TransactionSource source,
    TransactionWalletSummary wallet,
    TransactionCategorySummary category,
    Instant createdAt,
    Instant updatedAt) {

  public static TransactionResponse from(Transaction tx) {
    return new TransactionResponse(
        tx.getId(),
        tx.getType(),
        tx.getAmount(),
        tx.getNote(),
        tx.getTransactionDate(),
        tx.getSource(),
        TransactionWalletSummary.from(tx.getWallet()),
        TransactionCategorySummary.from(tx.getCategory()),
        tx.getCreatedAt(),
        tx.getUpdatedAt());
  }
}
