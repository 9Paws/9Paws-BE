package com.ninepaws.backend.repositories.projection;

import com.ninepaws.backend.enums.TransactionType;
import java.math.BigDecimal;

public interface TransactionTypeTotalProjection {

  TransactionType getType();

  BigDecimal getTotalAmount();
}
