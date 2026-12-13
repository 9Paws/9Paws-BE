package com.ninepaws.backend.dtos.splitbill;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;

public record CreateSplitItemRequest(
    @NotBlank(message = "Tên món không được để trống")
        @Size(max = 150, message = "Tên món không được vượt quá 150 ký tự")
        String name,
    @Min(value = 1, message = "Số lượng phải lớn hơn hoặc bằng 1") int quantity,
    @NotNull(message = "Đơn giá không được để trống")
        @DecimalMin(value = "0.01", message = "Đơn giá phải tối thiểu 0.01")
        @Digits(integer = 16, fraction = 2, message = "Đơn giá không hợp lệ")
        BigDecimal unitPrice,
    @NotEmpty(message = "Phải chọn ít nhất 1 thành viên chia món")
        List<Integer> sharedParticipantIndexes) {}
