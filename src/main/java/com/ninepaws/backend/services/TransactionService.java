package com.ninepaws.backend.services;

import com.ninepaws.backend.dtos.transaction.CreateTransactionRequest;
import com.ninepaws.backend.dtos.transaction.MonthlyTransactionHistoryResponse;
import com.ninepaws.backend.dtos.transaction.QuickChangeCategoryRequest;
import com.ninepaws.backend.dtos.transaction.TransactionResponse;
import com.ninepaws.backend.dtos.transaction.UpdateTransactionRequest;
import com.ninepaws.backend.enums.TransactionType;
import java.util.UUID;

public interface TransactionService {

  MonthlyTransactionHistoryResponse getMonthlyHistory(
      UUID userId,
      Integer month,
      Integer year,
      TransactionType type,
      UUID categoryId,
      UUID walletId,
      String keyword);

  TransactionResponse getTransactionById(UUID userId, UUID transactionId);

  TransactionResponse createManualTransaction(UUID userId, CreateTransactionRequest request);

  TransactionResponse updateTransaction(
      UUID userId, UUID transactionId, UpdateTransactionRequest request);

  TransactionResponse quickChangeCategory(
      UUID userId, UUID transactionId, QuickChangeCategoryRequest request);

  void deleteTransaction(UUID userId, UUID transactionId);
}
