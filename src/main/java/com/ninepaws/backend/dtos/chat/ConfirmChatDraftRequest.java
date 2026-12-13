package com.ninepaws.backend.dtos.chat;

import com.ninepaws.backend.enums.TransactionType;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record ConfirmChatDraftRequest(
    TransactionType type,
    @DecimalMin(value = "0.01", message = "Số tiền phải lớn hơn 0")
        @DecimalMax(value = "9999999999999999.99", message = "Số tiền vượt quá giới hạn cho phép")
        @Digits(
            integer = 16,
            fraction = 2,
            message = "Số tiền chỉ hỗ trợ tối đa 2 chữ số thập phân")
        BigDecimal amount,
    UUID categoryId,
    UUID walletId,
    Instant transactionDate,
    @Size(max = 255, message = "Ghi chú tối đa 255 ký tự") String note) {}
