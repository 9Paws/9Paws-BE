package com.ninepaws.backend.dtos.dashboard;

import java.math.BigDecimal;

public record TrendPointDto(int year, int month, String label, BigDecimal totalExpense) {}
