package com.ninepaws.backend.dtos.category;

import com.ninepaws.backend.enums.TransactionType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record CreateCategoryRequest(
    @NotBlank(message = "Tên danh mục không được để trống")
        @Size(max = 100, message = "Tên danh mục không được vượt quá 100 ký tự")
        String name,
    @NotNull(message = "Loại danh mục không được để trống") TransactionType type,
    @Size(max = 100, message = "Tên nhóm không được vượt quá 100 ký tự") String groupName,
    @NotBlank(message = "Biểu tượng danh mục không được để trống") String iconUrl,
    @Pattern(regexp = "^#[0-9A-Fa-f]{6}$", message = "Mã màu phải đúng định dạng HEX #RRGGBB")
        String colorCode) {}
