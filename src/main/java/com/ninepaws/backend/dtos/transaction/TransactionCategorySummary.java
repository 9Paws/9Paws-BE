package com.ninepaws.backend.dtos.transaction;

import com.ninepaws.backend.entities.Category;
import com.ninepaws.backend.enums.TransactionType;
import java.util.UUID;

public record TransactionCategorySummary(
    UUID id, String name, TransactionType type, String iconUrl, String colorCode) {

  public static TransactionCategorySummary from(Category category) {
    if (category == null) {
      return null;
    }
    return new TransactionCategorySummary(
        category.getId(),
        category.getName(),
        category.getType(),
        category.getIconUrl(),
        category.getColorCode());
  }
}
