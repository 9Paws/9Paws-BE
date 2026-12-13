package com.ninepaws.backend.services.impl;

import com.ninepaws.backend.events.TransactionChangedEvent;
import com.ninepaws.backend.services.BudgetAlertService;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class BudgetAlertEventListener {

  private final BudgetAlertService budgetAlertService;

  @EventListener
  public void onTransactionChanged(TransactionChangedEvent event) {
    budgetAlertService.evaluateBudgetsForTransactionChange(event);
  }
}
