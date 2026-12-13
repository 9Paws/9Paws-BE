package com.ninepaws.backend.dtos.category;

import com.ninepaws.backend.entities.Category;
import com.ninepaws.backend.enums.TransactionType;
import java.time.Instant;
import java.util.UUID;

public record CategoryResponse(
    UUID id,
    String name,
    TransactionType type,
    String groupName,
    String iconUrl,
    String colorCode,
    boolean isPopular,
    boolean isSystem,
    Instant createdAt) {

  public static CategoryResponse from(Category category) {
    return new CategoryResponse(
        category.getId(),
        category.getName(),
        category.getType(),
        category.getGroupName(),
        category.getIconUrl(),
        category.getColorCode(),
        category.isPopular(),
        category.getUser() == null,
        category.getCreatedAt());
  }
}
