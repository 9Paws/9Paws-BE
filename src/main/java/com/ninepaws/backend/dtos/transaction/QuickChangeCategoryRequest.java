package com.ninepaws.backend.dtos.transaction;

import jakarta.validation.constraints.NotNull;
import java.util.UUID;

public record QuickChangeCategoryRequest(
    @NotNull(message = "Danh mục mới không được để trống") UUID categoryId) {}
