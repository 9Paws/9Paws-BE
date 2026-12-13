package com.ninepaws.backend.dtos.budget;

import com.ninepaws.backend.dtos.dashboard.TrendPointDto;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public record CategorySpendingTrendResponse(
    UUID categoryId,
    String categoryName,
    BigDecimal averageFivePreviousMonths,
    List<TrendPointDto> points) {}
