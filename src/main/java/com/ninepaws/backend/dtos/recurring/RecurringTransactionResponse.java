package com.ninepaws.backend.dtos.recurring;

import com.ninepaws.backend.dtos.transaction.TransactionCategorySummary;
import com.ninepaws.backend.dtos.transaction.TransactionWalletSummary;
import com.ninepaws.backend.entities.RecurringTransaction;
import com.ninepaws.backend.enums.RecurringFrequency;
import com.ninepaws.backend.enums.TransactionType;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record RecurringTransactionResponse(
    UUID id,
    String title,
    TransactionType type,
    BigDecimal estimatedAmount,
    RecurringFrequency frequency,
    Integer dayOfPeriod,
    LocalDate startDate,
    LocalDate endDate,
    LocalDate nextOccurrenceDate,
    boolean isActive,
    TransactionWalletSummary wallet,
    TransactionCategorySummary category,
    Instant createdAt,
    Instant updatedAt) {

  public static RecurringTransactionResponse from(RecurringTransaction recurring) {
    return new RecurringTransactionResponse(
        recurring.getId(),
        recurring.getTitle(),
        recurring.getType(),
        recurring.getEstimatedAmount(),
        recurring.getFrequency(),
        recurring.getDayOfPeriod(),
        recurring.getStartDate(),
        recurring.getEndDate(),
        recurring.getNextOccurrenceDate(),
        recurring.isActive(),
        TransactionWalletSummary.from(recurring.getWallet()),
        TransactionCategorySummary.from(recurring.getCategory()),
        recurring.getCreatedAt(),
        recurring.getUpdatedAt());
  }
}
