package com.ninepaws.backend.dtos.splitbill;

import com.ninepaws.backend.enums.ParticipantPaymentStatus;
import jakarta.validation.constraints.NotNull;

public record UpdateParticipantPaymentStatusRequest(
    @NotNull(message = "Trạng thái thanh toán không được để trống")
        ParticipantPaymentStatus paymentStatus) {}
