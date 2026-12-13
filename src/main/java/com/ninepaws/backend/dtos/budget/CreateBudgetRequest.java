package com.ninepaws.backend.dtos.budget;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.util.UUID;

public record CreateBudgetRequest(
    UUID categoryId,
    @NotNull(message = "Tháng không được để trống")
        @Min(value = 1, message = "Tháng phải từ 1 đến 12")
        @Max(value = 12, message = "Tháng phải từ 1 đến 12")
        Integer month,
    @NotNull(message = "Năm không được để trống")
        @Min(value = 2000, message = "Năm phải từ 2000 đến 2100")
        @Max(value = 2100, message = "Năm phải từ 2000 đến 2100")
        Integer year,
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
