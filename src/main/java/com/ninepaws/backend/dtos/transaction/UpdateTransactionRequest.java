package com.ninepaws.backend.dtos.transaction;

import com.ninepaws.backend.enums.TransactionType;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record UpdateTransactionRequest(
    UUID walletId,
    @NotNull(message = "Danh mục không được để trống") UUID categoryId,
    @NotNull(message = "Loại giao dịch không được để trống") TransactionType type,
    @NotNull(message = "Số tiền không được để trống")
        @DecimalMin(value = "0.01", message = "Số tiền giao dịch phải lớn hơn hoặc bằng 0.01")
        @Digits(
            integer = 16,
            fraction = 2,
            message = "Số tiền tối đa 16 chữ số nguyên và 2 chữ số thập phân")
        BigDecimal amount,
    @Size(max = 255, message = "Ghi chú không được vượt quá 255 ký tự") String note,
    @NotNull(message = "Ngày giờ giao dịch không được để trống") Instant transactionDate) {}
