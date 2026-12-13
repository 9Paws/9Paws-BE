package com.ninepaws.backend.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.ninepaws.backend.entities.ChatMessage;
import com.ninepaws.backend.enums.ChatMode;
import com.ninepaws.backend.enums.ChatSender;
import com.ninepaws.backend.enums.TransactionType;
import com.ninepaws.backend.exceptions.BaseAppException;
import com.ninepaws.backend.exceptions.error.ChatErrorCode;
import com.ninepaws.backend.services.impl.MiuMiuAdvisorTools;
import com.ninepaws.backend.services.impl.MiuMiuAiGateway;
import com.ninepaws.backend.services.impl.MiuMiuTransactionTools;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.beans.factory.ObjectProvider;

@ExtendWith(MockitoExtension.class)
class MiuMiuAiGatewayTest {

  @Mock private ObjectProvider<ChatModel> chatModelProvider;
  @Mock private ChatModel chatModel;

  private MiuMiuAdvisorTools advisorTools;
  private MiuMiuTransactionTools transactionTools;
  private MiuMiuAiGateway gateway;
  private UUID userId;

  @BeforeEach
  void setUp() {
    advisorTools =
        new MiuMiuAdvisorTools(
            mock(DashboardService.class),
            mock(BudgetService.class),
            mock(WalletService.class),
            mock(TransactionService.class),
            mock(RecurringTransactionService.class),
            mock(SplitBillService.class));
    transactionTools = new MiuMiuTransactionTools(null, null);
    gateway =
        new MiuMiuAiGateway(
            chatModelProvider, advisorTools, transactionTools, "real-gemini-test-key");
    userId = UUID.randomUUID();
  }

  @Test
  @DisplayName("Throws 503 CHAT_805 without invoking ChatModel when API key is dummy or blank")
  void shouldRejectUnconfiguredApiKey() {
    MiuMiuAiGateway dummyGateway =
        new MiuMiuAiGateway(chatModelProvider, advisorTools, transactionTools, "dummy-api-key");

    assertThatThrownBy(() -> dummyGateway.askAdvisor(userId, List.of(), "Xin chào"))
        .isInstanceOf(BaseAppException.class)
        .satisfies(
            ex ->
                assertThat(((BaseAppException) ex).getErrorCode())
                    .isEqualTo(ChatErrorCode.AI_SERVICE_UNAVAILABLE));

    MiuMiuAiGateway blankGateway =
        new MiuMiuAiGateway(chatModelProvider, advisorTools, transactionTools, "   ");
    assertThatThrownBy(() -> blankGateway.extractTransactionDraft(userId, List.of(), "Ăn phở 50k"))
        .isInstanceOf(BaseAppException.class)
        .satisfies(
            ex ->
                assertThat(((BaseAppException) ex).getErrorCode())
                    .isEqualTo(ChatErrorCode.AI_SERVICE_UNAVAILABLE));

    verifyNoInteractions(chatModel);
  }

  @Test
  @DisplayName(
      "ADVISOR_RAG passes only MiuMiuAdvisorTools + ToolContext userId and splits ---ADVICE---")
  void shouldCallAdvisorWithToolsAndSplitAdvice() {
    when(chatModelProvider.getIfAvailable()).thenReturn(chatModel);
    when(chatModel.getOptions()).thenReturn(ToolCallingChatOptions.builder().build());
    when(chatModel.call(any(Prompt.class)))
        .thenReturn(
            new ChatResponse(
                List.of(
                    new Generation(
                        new AssistantMessage(
                            "Bạn đã tiêu 3.420.000đ cho Ăn uống.\n---ADVICE---\nHãy nấu ăn tại nhà thêm 2 bữa/tuần!")))));

    ChatMessage oldUserMsg =
        ChatMessage.builder()
            .sender(ChatSender.USER)
            .chatMode(ChatMode.ADVISOR_RAG)
            .content("Tháng này sao rồi?")
            .build();
    MiuMiuAiGateway.AdvisorReply reply =
        gateway.askAdvisor(
            userId, List.of(oldUserMsg), "Chi tiêu ăn uống {curated} bao nhiêu rồi Miu Miu?");

    assertThat(reply.content()).isEqualTo("Bạn đã tiêu 3.420.000đ cho Ăn uống.");
    assertThat(reply.advice()).isEqualTo("Hãy nấu ăn tại nhà thêm 2 bữa/tuần!");

    ArgumentCaptor<Prompt> promptCaptor = ArgumentCaptor.forClass(Prompt.class);
    verify(chatModel).call(promptCaptor.capture());
    Prompt sentPrompt = promptCaptor.getValue();

    List<Message> sentMessages = sentPrompt.getInstructions();
    assertThat(sentMessages).hasSize(3);
    assertThat(sentMessages.get(0)).isInstanceOf(SystemMessage.class);
    assertThat(sentMessages.get(1)).isInstanceOf(UserMessage.class);
    assertThat(sentMessages.get(2)).isInstanceOf(UserMessage.class);
    assertThat(sentMessages.get(2).getText())
        .isEqualTo("Chi tiêu ăn uống {curated} bao nhiêu rồi Miu Miu?");

    ToolCallingChatOptions options = (ToolCallingChatOptions) sentPrompt.getOptions();
    assertThat(options.getToolContext()).containsEntry("userId", userId);
    assertThat(options.getToolCallbacks())
        .extracting(cb -> cb.getToolDefinition().name())
        .containsExactlyInAnyOrder(
            "getDashboardSummary",
            "getMonthlyBudgetOverview",
            "getUserWalletsSummary",
            "searchRecentTransactions",
            "getUpcomingRecurringTransactions",
            "getCollectingSplitBills");

    // Without ---ADVICE--- delimiter
    when(chatModel.call(any(Prompt.class)))
        .thenReturn(new ChatResponse(List.of(new Generation(new AssistantMessage("Trả lời gọn")))));
    MiuMiuAiGateway.AdvisorReply singleReply = gateway.askAdvisor(userId, List.of(), "Ngắn gọn?");
    assertThat(singleReply.content()).isEqualTo("Trả lời gọn");
    assertThat(singleReply.advice()).isNull();
  }

  @Test
  @DisplayName(
      "ADD_TRANSACTION passes MiuMiuTransactionTools, avoids StTemplateRenderer crash on {}, parses markdown JSON, and downgrades broken JSON")
  void shouldExtractDraftSafelyEvenWithCurlyBracesOrMarkdownOrMalformedJson() {
    when(chatModelProvider.getIfAvailable()).thenReturn(chatModel);
    when(chatModel.getOptions()).thenReturn(ToolCallingChatOptions.builder().build());
    UUID catId = UUID.fromString("b0000001-0000-0000-0000-000000000001");
    UUID walletId = UUID.randomUUID();
    String fencedJson =
        """
        ```json
        {
          "readyForDraft": true,
          "assistantMessage": "Miu Miu đã bóc tách xong giao dịch, bạn kiểm tra lại nha!",
          "type": "EXPENSE",
          "amount": 55000,
          "note": "Bún bò Huế",
          "categoryId": "%s",
          "walletId": "%s",
          "transactionDateIso": "2026-12-13T12:35:00+07:00"
        }
        ```
        """
            .formatted(catId, walletId);

    when(chatModel.call(any(Prompt.class)))
        .thenReturn(new ChatResponse(List.of(new Generation(new AssistantMessage(fencedJson)))));

    var result =
        gateway.extractTransactionDraft(
            userId, List.of(), "Trưa nay ăn bún bò Huế {json-like} 55k bằng VCB");

    assertThat(result.readyForDraft()).isTrue();
    assertThat(result.type()).isEqualTo(TransactionType.EXPENSE);
    assertThat(result.amount()).isEqualByComparingTo(new BigDecimal("55000"));
    assertThat(result.note()).isEqualTo("Bún bò Huế");
    assertThat(result.categoryId()).isEqualTo(catId);
    assertThat(result.walletId()).isEqualTo(walletId);

    ArgumentCaptor<Prompt> promptCaptor = ArgumentCaptor.forClass(Prompt.class);
    verify(chatModel).call(promptCaptor.capture());
    ToolCallingChatOptions options = (ToolCallingChatOptions) promptCaptor.getValue().getOptions();
    assertThat(options.getToolContext()).containsEntry("userId", userId);
    assertThat(options.getToolCallbacks())
        .extracting(cb -> cb.getToolDefinition().name())
        .containsExactlyInAnyOrder("getUserActiveWallets", "getUserCategories");

    // Malformed JSON -> graceful clarification downgrade instead of 500
    when(chatModel.call(any(Prompt.class)))
        .thenReturn(
            new ChatResponse(
                List.of(new Generation(new AssistantMessage("{not valid json response")))));
    var downgraded = gateway.extractTransactionDraft(userId, List.of(), "chi 20k");
    assertThat(downgraded.readyForDraft()).isFalse();
    assertThat(downgraded.assistantMessage()).isNotBlank();

    // Upstream exception -> 503 CHAT_805
    when(chatModel.call(any(Prompt.class))).thenThrow(new RuntimeException("Gemini timeout"));
    assertThatThrownBy(() -> gateway.extractTransactionDraft(userId, List.of(), "chi 20k"))
        .isInstanceOf(BaseAppException.class)
        .satisfies(
            ex ->
                assertThat(((BaseAppException) ex).getErrorCode())
                    .isEqualTo(ChatErrorCode.AI_SERVICE_UNAVAILABLE));
  }
}
