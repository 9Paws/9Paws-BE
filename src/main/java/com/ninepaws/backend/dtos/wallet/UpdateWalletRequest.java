package com.ninepaws.backend.dtos.wallet;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;

public record UpdateWalletRequest(
    @NotBlank(message = "Tên ví không được để trống")
        @Size(max = 100, message = "Tên ví không được vượt quá 100 ký tự")
        String name,
    Boolean isDefault,
    @Digits(
            integer = 16,
            fraction = 2,
            message = "Mục tiêu tối đa 16 chữ số nguyên và 2 chữ số thập phân")
        BigDecimal targetAmount,
    LocalDate targetDate,
    String iconUrl) {}
