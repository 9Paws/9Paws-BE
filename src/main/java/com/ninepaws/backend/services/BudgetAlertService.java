package com.ninepaws.backend.services;

import com.ninepaws.backend.entities.Budget;
import com.ninepaws.backend.events.TransactionChangedEvent;
import java.math.BigDecimal;

public interface BudgetAlertService {

  void evaluateBudgetsForTransactionChange(TransactionChangedEvent event);

  BigDecimal evaluateLockedBudget(Budget budget);
}
