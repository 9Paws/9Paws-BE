package com.ninepaws.backend.services;

import com.ninepaws.backend.dtos.chat.ChatMessageResponse;
import com.ninepaws.backend.dtos.chat.ChatSuggestionsResponse;
import com.ninepaws.backend.dtos.chat.ConfirmChatDraftRequest;
import com.ninepaws.backend.dtos.chat.ConfirmChatDraftResponse;
import com.ninepaws.backend.dtos.chat.SendChatMessageRequest;
import com.ninepaws.backend.dtos.chat.SendChatMessageResponse;
import com.ninepaws.backend.dtos.chat.UpdateChatDraftRequest;
import com.ninepaws.backend.enums.ChatMode;
import java.util.UUID;
import org.springframework.data.domain.Page;

public interface ChatService {

  Page<ChatMessageResponse> getMessages(UUID userId, ChatMode mode, int page, int size);

  SendChatMessageResponse sendMessage(UUID userId, SendChatMessageRequest request);

  ChatMessageResponse updateDraft(UUID userId, UUID messageId, UpdateChatDraftRequest request);

  ConfirmChatDraftResponse confirmTransactionDraft(
      UUID userId, UUID messageId, ConfirmChatDraftRequest request);

  void clearHistory(UUID userId, ChatMode mode);

  ChatSuggestionsResponse getSuggestions(UUID userId);
}
