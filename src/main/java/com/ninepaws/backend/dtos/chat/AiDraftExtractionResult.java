package com.ninepaws.backend.dtos.chat;

import com.ninepaws.backend.enums.TransactionType;
import java.math.BigDecimal;
import java.util.UUID;

public record AiDraftExtractionResult(
    boolean readyForDraft,
    String assistantMessage,
    TransactionType type,
    BigDecimal amount,
    String note,
    UUID categoryId,
    UUID walletId,
    String transactionDateIso) {}
