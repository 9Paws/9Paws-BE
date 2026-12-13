package com.ninepaws.backend.services;

import com.ninepaws.backend.dtos.transaction.UpdateTransactionRequest;
import com.ninepaws.backend.entities.Transaction;
import com.ninepaws.backend.enums.TransactionSource;
import com.ninepaws.backend.enums.TransactionType;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public interface TransactionLedgerService {

  Transaction recordTransaction(
      UUID userId,
      UUID walletId,
      UUID categoryId,
      TransactionType type,
      BigDecimal amount,
      String note,
      Instant transactionDate,
      TransactionSource source);

  Transaction updateTransaction(UUID userId, UUID transactionId, UpdateTransactionRequest request);

  Transaction quickChangeCategory(UUID userId, UUID transactionId, UUID newCategoryId);

  void deleteTransaction(UUID userId, UUID transactionId, boolean bypassSplitBillGuard);
}
