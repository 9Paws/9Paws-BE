package com.ninepaws.backend.dtos.dashboard;

import java.math.BigDecimal;
import java.util.UUID;

public record CategoryBreakdownItem(
    UUID categoryId,
    String categoryName,
    String iconUrl,
    String colorCode,
    BigDecimal amount,
    BigDecimal percentage,
    long transactionCount) {}
