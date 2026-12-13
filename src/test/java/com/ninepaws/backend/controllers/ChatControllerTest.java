package com.ninepaws.backend.controllers;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ninepaws.backend.dtos.chat.ChatMessageResponse;
import com.ninepaws.backend.dtos.chat.ChatSuggestionsResponse;
import com.ninepaws.backend.dtos.chat.ConfirmChatDraftResponse;
import com.ninepaws.backend.dtos.chat.SendChatMessageResponse;
import com.ninepaws.backend.dtos.transaction.TransactionCategorySummary;
import com.ninepaws.backend.dtos.transaction.TransactionResponse;
import com.ninepaws.backend.dtos.transaction.TransactionWalletSummary;
import com.ninepaws.backend.enums.ChatMode;
import com.ninepaws.backend.enums.ChatSender;
import com.ninepaws.backend.enums.TransactionSource;
import com.ninepaws.backend.enums.TransactionType;
import com.ninepaws.backend.enums.WalletType;
import com.ninepaws.backend.exceptions.BaseAppException;
import com.ninepaws.backend.exceptions.GlobalExceptionHandler;
import com.ninepaws.backend.exceptions.error.ChatErrorCode;
import com.ninepaws.backend.security.UserPrincipal;
import com.ninepaws.backend.services.ChatService;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

@ExtendWith(MockitoExtension.class)
class ChatControllerTest {

  @Mock private ChatService chatService;
  @InjectMocks private ChatController chatController;

  private MockMvc mockMvc;
  private UUID userId;

  @BeforeEach
  void setUp() {
    mockMvc =
        MockMvcBuilders.standaloneSetup(chatController)
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();
    userId = UUID.randomUUID();
    UserPrincipal principal =
        new UserPrincipal(userId, "mai@test.com", "pass", true, Collections.emptyList());
    SecurityContextHolder.getContext()
        .setAuthentication(
            new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities()));
  }

  @AfterEach
  void tearDown() {
    SecurityContextHolder.clearContext();
  }

  @Test
  @DisplayName(
      "Supports GET /messages, POST /messages (201), PATCH /draft, POST /confirm-transaction (with/without body), DELETE /messages, GET /suggestions")
  void shouldSupportAllSixChatEndpoints() throws Exception {
    UUID msgId = UUID.randomUUID();
    UUID txId = UUID.randomUUID();

    ChatMessageResponse botMsg =
        new ChatMessageResponse(
            msgId,
            ChatSender.BOT,
            ChatMode.ADD_TRANSACTION,
            "Kiểm tra giúp Miu Miu nha!",
            Map.of("draftStatus", "PENDING", "amount", 55000.00),
            null,
            Instant.now());
    ChatMessageResponse userMsg =
        new ChatMessageResponse(
            UUID.randomUUID(),
            ChatSender.USER,
            ChatMode.ADD_TRANSACTION,
            "Bún bò Huế 55k",
            null,
            null,
            Instant.now());

    when(chatService.getMessages(userId, ChatMode.ADD_TRANSACTION, 0, 20))
        .thenReturn(new PageImpl<>(List.of(botMsg), PageRequest.of(0, 20), 1));
    mockMvc
        .perform(get("/api/v1/chat/messages").param("mode", "ADD_TRANSACTION"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.httpStatus").value(200))
        .andExpect(jsonPath("$.data.items[0].id").value(msgId.toString()))
        .andExpect(jsonPath("$.data.items[0].metadata.draftStatus").value("PENDING"));

    when(chatService.sendMessage(eq(userId), any()))
        .thenReturn(new SendChatMessageResponse(userMsg, botMsg));
    mockMvc
        .perform(
            post("/api/v1/chat/messages")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {
                      "chatMode": "ADD_TRANSACTION",
                      "content": "Bún bò Huế 55k"
                    }
                    """))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.httpStatus").value(201))
        .andExpect(jsonPath("$.data.userMessage.sender").value("USER"))
        .andExpect(jsonPath("$.data.botMessage.id").value(msgId.toString()));

    when(chatService.updateDraft(eq(userId), eq(msgId), any())).thenReturn(botMsg);
    mockMvc
        .perform(
            patch("/api/v1/chat/messages/{messageId}/draft", msgId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"amount\": 60000, \"note\": \"Bún bò\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.httpStatus").value(200))
        .andExpect(jsonPath("$.data.id").value(msgId.toString()));

    ChatMessageResponse confirmedMsg =
        new ChatMessageResponse(
            msgId,
            ChatSender.BOT,
            ChatMode.ADD_TRANSACTION,
            "Đã lưu!",
            Map.of("draftStatus", "CONFIRMED", "walletBalanceAfter", 8420000.00),
            txId,
            Instant.now());
    TransactionResponse txRes =
        new TransactionResponse(
            txId,
            TransactionType.EXPENSE,
            new BigDecimal("55000.00"),
            "Bún bò Huế",
            Instant.now(),
            TransactionSource.AI_CHAT,
            new TransactionWalletSummary(
                UUID.randomUUID(), "Thẻ VCB", WalletType.BANK, true, "VCB", null),
            new TransactionCategorySummary(
                UUID.randomUUID(), "Ẩm thực", TransactionType.EXPENSE, "ic_food", "#FF6B35"),
            Instant.now(),
            Instant.now());
    ConfirmChatDraftResponse confirmRes =
        new ConfirmChatDraftResponse(confirmedMsg, txRes, new BigDecimal("8420000.00"));

    // Confirm without body
    when(chatService.confirmTransactionDraft(eq(userId), eq(msgId), isNull()))
        .thenReturn(confirmRes);
    mockMvc
        .perform(post("/api/v1/chat/messages/{messageId}/confirm-transaction", msgId))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.httpStatus").value(200))
        .andExpect(jsonPath("$.data.walletBalanceAfter").value(8420000.00))
        .andExpect(jsonPath("$.data.chatMessage.confirmedTransactionId").value(txId.toString()));

    // Confirm with partial override body
    when(chatService.confirmTransactionDraft(eq(userId), eq(msgId), any())).thenReturn(confirmRes);
    mockMvc
        .perform(
            post("/api/v1/chat/messages/{messageId}/confirm-transaction", msgId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"amount\": 55000}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.httpStatus").value(200));

    mockMvc
        .perform(delete("/api/v1/chat/messages").param("mode", "ADVISOR_RAG"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.httpStatus").value(200));
    verify(chatService).clearHistory(userId, ChatMode.ADVISOR_RAG);

    when(chatService.getSuggestions(userId))
        .thenReturn(new ChatSuggestionsResponse(List.of("Chi tiêu?"), List.of("Phở 50k")));
    mockMvc
        .perform(get("/api/v1/chat/suggestions"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.advisorSuggestions[0]").value("Chi tiêu?"))
        .andExpect(jsonPath("$.data.addTransactionSuggestions[0]").value("Phở 50k"));
  }

  @Test
  @DisplayName("Validates input, maps invalid enum WEB_400, and maps CHAT_801..806 error codes")
  void shouldValidateAndMapChatErrorCodes() throws Exception {
    UUID msgId = UUID.randomUUID();

    // @Valid 400 on POST /messages
    mockMvc
        .perform(
            post("/api/v1/chat/messages")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"chatMode\": null, \"content\": \"   \"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.errorCode").value("WEB_400_VAL"));

    // Invalid amount @Valid on PATCH /draft
    mockMvc
        .perform(
            patch("/api/v1/chat/messages/{messageId}/draft", msgId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"amount\": 0}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.errorCode").value("WEB_400_VAL"));

    // Invalid ChatMode enum query param
    mockMvc
        .perform(get("/api/v1/chat/messages").param("mode", "UNKNOWN_MODE"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.errorCode").value("WEB_400"));

    when(chatService.confirmTransactionDraft(eq(userId), eq(msgId), isNull()))
        .thenThrow(new BaseAppException(ChatErrorCode.CHAT_MESSAGE_NOT_FOUND));
    mockMvc
        .perform(post("/api/v1/chat/messages/{messageId}/confirm-transaction", msgId))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.errorCode").value("CHAT_801"));

    when(chatService.confirmTransactionDraft(eq(userId), eq(msgId), isNull()))
        .thenThrow(new BaseAppException(ChatErrorCode.CHAT_DRAFT_NOT_AVAILABLE));
    mockMvc
        .perform(post("/api/v1/chat/messages/{messageId}/confirm-transaction", msgId))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.errorCode").value("CHAT_802"));

    when(chatService.confirmTransactionDraft(eq(userId), eq(msgId), isNull()))
        .thenThrow(new BaseAppException(ChatErrorCode.CHAT_DRAFT_ALREADY_CONFIRMED));
    mockMvc
        .perform(post("/api/v1/chat/messages/{messageId}/confirm-transaction", msgId))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.errorCode").value("CHAT_803"));

    when(chatService.sendMessage(eq(userId), any()))
        .thenThrow(new BaseAppException(ChatErrorCode.AI_SERVICE_UNAVAILABLE));
    mockMvc
        .perform(
            post("/api/v1/chat/messages")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"chatMode\": \"ADVISOR_RAG\", \"content\": \"Hi\"}"))
        .andExpect(status().isServiceUnavailable())
        .andExpect(jsonPath("$.errorCode").value("CHAT_805"));

    when(chatService.sendMessage(eq(userId), any()))
        .thenThrow(new BaseAppException(ChatErrorCode.CHAT_RATE_LIMIT_EXCEEDED));
    mockMvc
        .perform(
            post("/api/v1/chat/messages")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"chatMode\": \"ADVISOR_RAG\", \"content\": \"Hi\"}"))
        .andExpect(status().isTooManyRequests())
        .andExpect(jsonPath("$.errorCode").value("CHAT_806"));
  }
}
