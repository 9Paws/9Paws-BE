package com.ninepaws.backend.repositories.projection;

import java.math.BigDecimal;

public interface MonthlyExpenseProjection {

  Integer getYear();

  Integer getMonth();

  BigDecimal getTotalAmount();
}
