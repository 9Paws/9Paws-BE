package com.ninepaws.backend.dtos.transaction;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record DailyTransactionGroupResponse(
    LocalDate date,
    BigDecimal totalExpense,
    BigDecimal totalIncome,
    List<TransactionResponse> transactions) {}
