package com.ninepaws.backend.dtos.chat;

import com.ninepaws.backend.dtos.transaction.TransactionResponse;
import java.math.BigDecimal;

public record ConfirmChatDraftResponse(
    ChatMessageResponse chatMessage,
    TransactionResponse transaction,
    BigDecimal walletBalanceAfter) {}
