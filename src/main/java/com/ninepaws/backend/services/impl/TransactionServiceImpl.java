package com.ninepaws.backend.services.impl;

import com.ninepaws.backend.dtos.transaction.CreateTransactionRequest;
import com.ninepaws.backend.dtos.transaction.DailyTransactionGroupResponse;
import com.ninepaws.backend.dtos.transaction.MonthlyTransactionHistoryResponse;
import com.ninepaws.backend.dtos.transaction.QuickChangeCategoryRequest;
import com.ninepaws.backend.dtos.transaction.TransactionResponse;
import com.ninepaws.backend.dtos.transaction.UpdateTransactionRequest;
import com.ninepaws.backend.entities.Transaction;
import com.ninepaws.backend.enums.TransactionSource;
import com.ninepaws.backend.enums.TransactionType;
import com.ninepaws.backend.exceptions.BaseAppException;
import com.ninepaws.backend.exceptions.error.TransactionErrorCode;
import com.ninepaws.backend.repositories.TransactionRepository;
import com.ninepaws.backend.services.TransactionLedgerService;
import com.ninepaws.backend.services.TransactionService;
import com.ninepaws.backend.utils.MoneyUtils;
import com.ninepaws.backend.utils.QueryUtils;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class TransactionServiceImpl implements TransactionService {

  private static final ZoneId BUSINESS_ZONE = TransactionLedgerServiceImpl.BUSINESS_ZONE;

  private final TransactionLedgerService ledgerService;
  private final TransactionRepository transactionRepository;

  @Override
  @Transactional(readOnly = true)
  public MonthlyTransactionHistoryResponse getMonthlyHistory(
      UUID userId,
      Integer month,
      Integer year,
      TransactionType type,
      UUID categoryId,
      UUID walletId,
      String keyword) {
    LocalDate today = LocalDate.now(BUSINESS_ZONE);
    int targetMonth = month != null ? month : today.getMonthValue();
    int targetYear = year != null ? year : today.getYear();

    if (targetMonth < 1 || targetMonth > 12 || targetYear < 2000 || targetYear > 2100) {
      throw new BaseAppException(TransactionErrorCode.INVALID_PERIOD);
    }

    LocalDate firstDay = LocalDate.of(targetYear, targetMonth, 1);
    Instant startInstant = firstDay.atStartOfDay(BUSINESS_ZONE).toInstant();
    Instant endInstant = firstDay.plusMonths(1).atStartOfDay(BUSINESS_ZONE).toInstant();
    String normalizedKeyword = QueryUtils.normalizeAndEscapeLike(keyword);

    List<Transaction> transactions =
        transactionRepository.findMonthlyHistory(
            userId, startInstant, endInstant, type, categoryId, walletId, normalizedKeyword);

    Map<LocalDate, List<Transaction>> grouped = new LinkedHashMap<>();
    BigDecimal monthlyExpense = MoneyUtils.ZERO;
    BigDecimal monthlyIncome = MoneyUtils.ZERO;

    for (Transaction tx : transactions) {
      LocalDate txDate = tx.getTransactionDate().atZone(BUSINESS_ZONE).toLocalDate();
      grouped.computeIfAbsent(txDate, k -> new ArrayList<>()).add(tx);
      if (tx.getType() == TransactionType.EXPENSE) {
        monthlyExpense = monthlyExpense.add(tx.getAmount());
      } else {
        monthlyIncome = monthlyIncome.add(tx.getAmount());
      }
    }

    List<DailyTransactionGroupResponse> dailyGroups =
        grouped.entrySet().stream()
            .map(
                entry -> {
                  BigDecimal dailyExpense = MoneyUtils.ZERO;
                  BigDecimal dailyIncome = MoneyUtils.ZERO;
                  List<TransactionResponse> items = new ArrayList<>(entry.getValue().size());
                  for (Transaction tx : entry.getValue()) {
                    if (tx.getType() == TransactionType.EXPENSE) {
                      dailyExpense = dailyExpense.add(tx.getAmount());
                    } else {
                      dailyIncome = dailyIncome.add(tx.getAmount());
                    }
                    items.add(TransactionResponse.from(tx));
                  }
                  return new DailyTransactionGroupResponse(
                      entry.getKey(), dailyExpense, dailyIncome, items);
                })
            .toList();

    return new MonthlyTransactionHistoryResponse(
        targetMonth, targetYear, transactions.size(), monthlyExpense, monthlyIncome, dailyGroups);
  }

  @Override
  @Transactional(readOnly = true)
  public TransactionResponse getTransactionById(UUID userId, UUID transactionId) {
    Transaction tx =
        transactionRepository
            .findByIdAndUserId(transactionId, userId)
            .orElseThrow(() -> new BaseAppException(TransactionErrorCode.TRANSACTION_NOT_FOUND));
    return TransactionResponse.from(tx);
  }

  @Override
  @Transactional
  public TransactionResponse createManualTransaction(
      UUID userId, CreateTransactionRequest request) {
    Transaction tx =
        ledgerService.recordTransaction(
            userId,
            request.walletId(),
            request.categoryId(),
            request.type(),
            request.amount(),
            request.note(),
            request.transactionDate(),
            TransactionSource.MANUAL);
    return TransactionResponse.from(tx);
  }

  @Override
  @Transactional
  public TransactionResponse updateTransaction(
      UUID userId, UUID transactionId, UpdateTransactionRequest request) {
    Transaction tx = ledgerService.updateTransaction(userId, transactionId, request);
    return TransactionResponse.from(tx);
  }

  @Override
  @Transactional
  public TransactionResponse quickChangeCategory(
      UUID userId, UUID transactionId, QuickChangeCategoryRequest request) {
    Transaction tx = ledgerService.quickChangeCategory(userId, transactionId, request.categoryId());
    return TransactionResponse.from(tx);
  }

  @Override
  @Transactional
  public void deleteTransaction(UUID userId, UUID transactionId) {
    ledgerService.deleteTransaction(userId, transactionId, false);
  }
}
