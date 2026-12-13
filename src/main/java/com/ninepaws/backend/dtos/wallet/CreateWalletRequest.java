package com.ninepaws.backend.dtos.wallet;

import com.ninepaws.backend.enums.WalletType;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public record CreateWalletRequest(
    @NotBlank(message = "Tên ví không được để trống")
        @Size(max = 100, message = "Tên ví không được vượt quá 100 ký tự")
        String name,
    @NotNull(message = "Loại ví không được để trống") WalletType type,
    UUID providerId,
    @PositiveOrZero(message = "Số dư khởi tạo phải lớn hơn hoặc bằng 0")
        @Digits(
            integer = 16,
            fraction = 2,
            message = "Số dư tối đa 16 chữ số nguyên và 2 chữ số thập phân")
        BigDecimal balance,
    Boolean isDefault,
    @Digits(
            integer = 16,
            fraction = 2,
            message = "Mục tiêu tối đa 16 chữ số nguyên và 2 chữ số thập phân")
        BigDecimal targetAmount,
    LocalDate targetDate,
    String iconUrl) {}
