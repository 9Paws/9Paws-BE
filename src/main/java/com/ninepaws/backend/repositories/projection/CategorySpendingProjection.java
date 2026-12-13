package com.ninepaws.backend.repositories.projection;

import java.math.BigDecimal;
import java.util.UUID;

public interface CategorySpendingProjection {

  UUID getCategoryId();

  String getCategoryName();

  String getIconUrl();

  String getColorCode();

  BigDecimal getTotalAmount();

  Long getTransactionCount();
}
