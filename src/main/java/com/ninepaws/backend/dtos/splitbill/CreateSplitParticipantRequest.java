package com.ninepaws.backend.dtos.splitbill;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

public record CreateSplitParticipantRequest(
    @NotBlank(message = "Tên thành viên không được để trống")
        @Size(max = 100, message = "Tên thành viên không được vượt quá 100 ký tự")
        String name,
    String avatarUrl,
    boolean isHost,
    BigDecimal amountOwed,
    @Size(max = 255, message = "Ghi chú không được vượt quá 255 ký tự") String customNote) {}
