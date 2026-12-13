package com.ninepaws.backend.dtos.budget;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;

public record UpdateBudgetRequest(
    @NotNull(message = "Hạn mức ngân sách không được để trống")
        @DecimalMin(value = "0.01", message = "Hạn mức ngân sách phải lớn hơn 0")
        @Digits(
            integer = 16,
            fraction = 2,
            message = "Hạn mức ngân sách chỉ hỗ trợ tối đa 2 chữ số thập phân")
        BigDecimal amountLimit,
    @Min(value = 1, message = "Ngưỡng cảnh báo phải từ 1 đến 100")
        @Max(value = 100, message = "Ngưỡng cảnh báo phải từ 1 đến 100")
        Integer alertThreshold) {}
