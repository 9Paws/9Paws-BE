package com.ninepaws.backend.events;

import java.time.YearMonth;
import java.util.Set;
import java.util.UUID;

public record TransactionChangedEvent(
    UUID userId, Set<UUID> affectedCategoryIds, Set<YearMonth> affectedYearMonths) {

  public TransactionChangedEvent {
    affectedCategoryIds = affectedCategoryIds == null ? Set.of() : Set.copyOf(affectedCategoryIds);
    affectedYearMonths = affectedYearMonths == null ? Set.of() : Set.copyOf(affectedYearMonths);
  }
}
