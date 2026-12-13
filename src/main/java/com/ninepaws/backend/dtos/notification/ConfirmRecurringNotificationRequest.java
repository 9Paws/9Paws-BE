package com.ninepaws.backend.dtos.notification;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;

public record ConfirmRecurringNotificationRequest(
    @DecimalMin(value = "0.01", message = "Số tiền thực tế phải tối thiểu là 0.01")
        @Digits(
            integer = 16,
            fraction = 2,
            message = "Số tiền thực tế không được vượt quá 16 chữ số nguyên và 2 chữ số thập phân")
        BigDecimal actualAmount,
    @Size(max = 255, message = "Ghi chú không được vượt quá 255 ký tự") String note,
    Instant transactionDate) {}
