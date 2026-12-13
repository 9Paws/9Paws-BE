package com.ninepaws.backend.dtos.chat;

import com.ninepaws.backend.entities.ChatMessage;
import com.ninepaws.backend.enums.ChatMode;
import com.ninepaws.backend.enums.ChatSender;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public record ChatMessageResponse(
    UUID id,
    ChatSender sender,
    ChatMode chatMode,
    String content,
    Map<String, Object> metadata,
    UUID confirmedTransactionId,
    Instant createdAt) {

  public static ChatMessageResponse from(ChatMessage message) {
    UUID confirmedTxId =
        message.getConfirmedTransaction() != null
            ? message.getConfirmedTransaction().getId()
            : null;
    return new ChatMessageResponse(
        message.getId(),
        message.getSender(),
        message.getChatMode(),
        message.getContent(),
        message.getMetadata(),
        confirmedTxId,
        message.getCreatedAt());
  }
}
