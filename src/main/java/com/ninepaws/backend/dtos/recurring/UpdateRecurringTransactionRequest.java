package com.ninepaws.backend.dtos.recurring;

import com.ninepaws.backend.enums.RecurringFrequency;
import com.ninepaws.backend.enums.TransactionType;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public record UpdateRecurringTransactionRequest(
    @NotNull(message = "Ví thanh toán không được để trống") UUID walletId,
    @NotNull(message = "Danh mục không được để trống") UUID categoryId,
    @NotBlank(message = "Tên khoản định kỳ không được để trống")
        @Size(max = 150, message = "Tên khoản định kỳ không được vượt quá 150 ký tự")
        String title,
    @NotNull(message = "Loại giao dịch không được để trống") TransactionType type,
    @NotNull(message = "Số tiền dự kiến không được để trống")
        @DecimalMin(value = "0.01", message = "Số tiền dự kiến phải lớn hơn 0")
        @Digits(
            integer = 16,
            fraction = 2,
            message = "Số tiền dự kiến chỉ hỗ trợ tối đa 2 chữ số thập phân")
        BigDecimal estimatedAmount,
    @NotNull(message = "Chu kỳ lặp lại không được để trống") RecurringFrequency frequency,
    @Min(value = 1, message = "Ngày lặp lại phải từ 1 đến 31")
        @Max(value = 31, message = "Ngày lặp lại phải từ 1 đến 31")
        Integer dayOfPeriod,
    @NotNull(message = "Ngày bắt đầu không được để trống") LocalDate startDate,
    LocalDate endDate,
    Boolean isActive) {}
