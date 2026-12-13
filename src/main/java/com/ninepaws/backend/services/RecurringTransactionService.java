package com.ninepaws.backend.services;

import com.ninepaws.backend.dtos.recurring.CreateRecurringTransactionRequest;
import com.ninepaws.backend.dtos.recurring.RecurringTransactionResponse;
import com.ninepaws.backend.dtos.recurring.UpdateRecurringTransactionRequest;
import java.util.List;
import java.util.UUID;

public interface RecurringTransactionService {

  List<RecurringTransactionResponse> getRecurringTransactions(UUID userId, Boolean isActive);

  RecurringTransactionResponse getRecurringTransactionById(UUID userId, UUID recurringId);

  RecurringTransactionResponse createRecurringTransaction(
      UUID userId, CreateRecurringTransactionRequest request);

  RecurringTransactionResponse updateRecurringTransaction(
      UUID userId, UUID recurringId, UpdateRecurringTransactionRequest request);

  RecurringTransactionResponse toggleRecurringTransaction(
      UUID userId, UUID recurringId, Boolean isActive);

  void deleteRecurringTransaction(UUID userId, UUID recurringId);
}
