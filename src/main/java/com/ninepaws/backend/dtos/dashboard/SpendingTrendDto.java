package com.ninepaws.backend.dtos.dashboard;

import java.math.BigDecimal;
import java.util.List;

public record SpendingTrendDto(BigDecimal averageExpense, List<TrendPointDto> points) {}
