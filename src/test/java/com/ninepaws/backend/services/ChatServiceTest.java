package com.ninepaws.backend.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ninepaws.backend.configs.AiChatProperties;
import com.ninepaws.backend.dtos.chat.AiDraftExtractionResult;
import com.ninepaws.backend.dtos.chat.ChatMessageResponse;
import com.ninepaws.backend.dtos.chat.ConfirmChatDraftRequest;
import com.ninepaws.backend.dtos.chat.ConfirmChatDraftResponse;
import com.ninepaws.backend.dtos.chat.SendChatMessageRequest;
import com.ninepaws.backend.dtos.chat.SendChatMessageResponse;
import com.ninepaws.backend.dtos.chat.UpdateChatDraftRequest;
import com.ninepaws.backend.entities.Category;
import com.ninepaws.backend.entities.ChatMessage;
import com.ninepaws.backend.entities.Transaction;
import com.ninepaws.backend.entities.User;
import com.ninepaws.backend.entities.Wallet;
import com.ninepaws.backend.enums.ChatMode;
import com.ninepaws.backend.enums.ChatSender;
import com.ninepaws.backend.enums.TransactionSource;
import com.ninepaws.backend.enums.TransactionType;
import com.ninepaws.backend.enums.WalletType;
import com.ninepaws.backend.exceptions.BaseAppException;
import com.ninepaws.backend.exceptions.error.CategoryErrorCode;
import com.ninepaws.backend.exceptions.error.ChatErrorCode;
import com.ninepaws.backend.exceptions.error.WalletErrorCode;
import com.ninepaws.backend.repositories.CategoryRepository;
import com.ninepaws.backend.repositories.ChatMessageRepository;
import com.ninepaws.backend.repositories.UserRepository;
import com.ninepaws.backend.repositories.WalletRepository;
import com.ninepaws.backend.services.impl.ChatRateLimiter;
import com.ninepaws.backend.services.impl.ChatServiceImpl;
import com.ninepaws.backend.services.impl.MiuMiuAiGateway;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

@ExtendWith(MockitoExtension.class)
class ChatServiceTest {

  @Mock private ChatMessageRepository chatMessageRepository;
  @Mock private UserRepository userRepository;
  @Mock private WalletRepository walletRepository;
  @Mock private CategoryRepository categoryRepository;
  @Mock private TransactionLedgerService transactionLedgerService;
  @Mock private ChatRateLimiter chatRateLimiter;
  @Mock private MiuMiuAiGateway aiGateway;
  @Mock private TransactionTemplate transactionTemplate;

  private AiChatProperties aiChatProperties;
  private Clock fixedClock;
  private ChatServiceImpl chatService;

  private UUID userId;
  private User user;
  private UUID vcbWalletId;
  private Wallet vcbWallet;
  private UUID foodCatId;
  private Category foodCat;
  private UUID salaryCatId;
  private Category salaryCat;

  @BeforeEach
  void setUp() {
    aiChatProperties = new AiChatProperties();
    aiChatProperties.setHistoryLimit(10);
    aiChatProperties.setRateLimitPerMinute(15);
    fixedClock = Clock.fixed(Instant.parse("2026-12-13T05:30:00Z"), ZoneOffset.UTC);

    chatService =
        new ChatServiceImpl(
            chatMessageRepository,
            userRepository,
            walletRepository,
            categoryRepository,
            transactionLedgerService,
            chatRateLimiter,
            aiGateway,
            transactionTemplate,
            aiChatProperties,
            fixedClock);

    userId = UUID.randomUUID();
    user = User.builder().id(userId).fullName("Mai").email("mai@test.com").build();
    vcbWalletId = UUID.randomUUID();
    vcbWallet =
        Wallet.builder()
            .id(vcbWalletId)
            .user(user)
            .name("Thẻ VCB")
            .type(WalletType.BANK)
            .isDefault(true)
            .balance(new BigDecimal("8475000.00"))
            .isArchived(false)
            .build();
    foodCatId = UUID.randomUUID();
    foodCat =
        Category.builder()
            .id(foodCatId)
            .name("Ẩm thực")
            .type(TransactionType.EXPENSE)
            .iconUrl("ic_food")
            .colorCode("#FF6B35")
            .build();
    salaryCatId = UUID.randomUUID();
    salaryCat =
        Category.builder()
            .id(salaryCatId)
            .name("Lương")
            .type(TransactionType.INCOME)
            .iconUrl("ic_salary")
            .colorCode("#22C55E")
            .build();
  }

  private void enableTransactionTemplate() {
    when(transactionTemplate.execute(any()))
        .thenAnswer(
            inv -> {
              TransactionCallback<?> callback = inv.getArgument(0);
              return callback.doInTransaction(null);
            });
  }

  private void stubSaveEchoesWithIds() {
    when(chatMessageRepository.saveAndFlush(any(ChatMessage.class)))
        .thenAnswer(
            inv -> {
              ChatMessage msg = inv.getArgument(0);
              if (msg.getId() == null) {
                msg.setId(UUID.randomUUID());
              }
              if (msg.getCreatedAt() == null) {
                msg.setCreatedAt(fixedClock.instant());
              }
              return msg;
            });
  }

  @Test
  @DisplayName(
      "sendMessage is NOT @Transactional, checks rate limit first, commits user msg via TX template before AI call")
  void shouldInvokeAdvisorOutsideTransactionAndStoreAdviceMetadata() throws NoSuchMethodException {
    assertThat(
            ChatServiceImpl.class
                .getMethod("sendMessage", UUID.class, SendChatMessageRequest.class)
                .isAnnotationPresent(Transactional.class))
        .isFalse();

    enableTransactionTemplate();
    when(userRepository.findById(userId)).thenReturn(Optional.of(user));
    stubSaveEchoesWithIds();
    when(chatMessageRepository.findRecentByUserIdAndChatMode(
            eq(userId), eq(ChatMode.ADVISOR_RAG), any(Pageable.class)))
        .thenReturn(List.of());
    when(aiGateway.askAdvisor(eq(userId), eq(List.of()), eq("Tháng này tiêu bao nhiêu?")))
        .thenReturn(new MiuMiuAiGateway.AdvisorReply("Bạn đã tiêu 2tr.", "Tiết kiệm thêm nhé!"));

    SendChatMessageResponse res =
        chatService.sendMessage(
            userId, new SendChatMessageRequest(ChatMode.ADVISOR_RAG, "Tháng này tiêu bao nhiêu?"));

    assertThat(res.userMessage().sender()).isEqualTo(ChatSender.USER);
    assertThat(res.botMessage().sender()).isEqualTo(ChatSender.BOT);
    assertThat(res.botMessage().content()).isEqualTo("Bạn đã tiêu 2tr.");
    assertThat(res.botMessage().metadata()).containsEntry("advice", "Tiết kiệm thêm nhé!");

    InOrder order = inOrder(chatRateLimiter, transactionTemplate, aiGateway);
    order.verify(chatRateLimiter).enforceWithinLimit(userId);
    order.verify(transactionTemplate).execute(any());
    order.verify(aiGateway).askAdvisor(eq(userId), eq(List.of()), eq("Tháng này tiêu bao nhiêu?"));
    order.verify(transactionTemplate).execute(any());
  }

  @Test
  @DisplayName(
      "ADD_TRANSACTION short-circuits without calling AI when user has zero active wallets")
  void shouldShortCircuitWhenUserHasNoActiveWallet() {
    enableTransactionTemplate();
    when(userRepository.findById(userId)).thenReturn(Optional.of(user));
    when(walletRepository.findByUserIdAndIsArchivedFalse(userId)).thenReturn(List.of());
    stubSaveEchoesWithIds();

    SendChatMessageResponse res =
        chatService.sendMessage(
            userId, new SendChatMessageRequest(ChatMode.ADD_TRANSACTION, "Ăn phở 50k"));

    assertThat(res.botMessage().metadata()).isNull();
    assertThat(res.botMessage().content()).contains("chưa có ví");
    verify(aiGateway).ensureConfigured();
    verify(aiGateway, never()).extractTransactionDraft(any(), any(), any());
    verify(aiGateway, never()).askAdvisor(any(), any(), any());
  }

  @Test
  @DisplayName(
      "ADD_TRANSACTION isolates history after last confirmed BOT message, validates DB entities, and stores PENDING draft")
  void shouldIsolateHistoryAndPersistValidatedPendingDraft() {
    enableTransactionTemplate();
    when(userRepository.findById(userId)).thenReturn(Optional.of(user));
    when(walletRepository.findByUserIdAndIsArchivedFalse(userId)).thenReturn(List.of(vcbWallet));
    when(categoryRepository.findAvailableByIdForUser(foodCatId, userId))
        .thenReturn(Optional.of(foodCat));
    stubSaveEchoesWithIds();

    ChatMessage currentTurnStub =
        ChatMessage.builder()
            .id(UUID.randomUUID())
            .sender(ChatSender.USER)
            .chatMode(ChatMode.ADD_TRANSACTION)
            .content("Bún bò Huế 55k")
            .build();
    ChatMessage clarifyingBot =
        ChatMessage.builder()
            .id(UUID.randomUUID())
            .sender(ChatSender.BOT)
            .chatMode(ChatMode.ADD_TRANSACTION)
            .content("Khoản 55k đó tên gì?")
            .build();
    ChatMessage clarifyingUser =
        ChatMessage.builder()
            .id(UUID.randomUUID())
            .sender(ChatSender.USER)
            .chatMode(ChatMode.ADD_TRANSACTION)
            .content("Chi 55k")
            .build();
    ChatMessage previousConfirmedBot =
        ChatMessage.builder()
            .id(UUID.randomUUID())
            .sender(ChatSender.BOT)
            .chatMode(ChatMode.ADD_TRANSACTION)
            .content("Đã lưu phở!")
            .confirmedTransaction(Transaction.builder().id(UUID.randomUUID()).build())
            .build();
    ChatMessage oldUserBeforeConfirm =
        ChatMessage.builder()
            .id(UUID.randomUUID())
            .sender(ChatSender.USER)
            .chatMode(ChatMode.ADD_TRANSACTION)
            .content("Phở 40k")
            .build();

    // Newest-first order from repository
    when(chatMessageRepository.findRecentByUserIdAndChatMode(
            eq(userId), eq(ChatMode.ADD_TRANSACTION), any(Pageable.class)))
        .thenReturn(
            List.of(clarifyingBot, clarifyingUser, previousConfirmedBot, oldUserBeforeConfirm));

    when(aiGateway.extractTransactionDraft(eq(userId), any(), eq("Bún bò Huế 55k")))
        .thenReturn(
            new AiDraftExtractionResult(
                true,
                "Kiểm tra giúp Miu Miu nha!",
                TransactionType.EXPENSE,
                new BigDecimal("55000"),
                "Bún bò Huế",
                foodCatId,
                null, // fallback to default VCB wallet
                null));

    SendChatMessageResponse res =
        chatService.sendMessage(
            userId, new SendChatMessageRequest(ChatMode.ADD_TRANSACTION, "Bún bò Huế 55k"));

    @SuppressWarnings("unchecked")
    ArgumentCaptor<List<ChatMessage>> historyCaptor = ArgumentCaptor.forClass(List.class);
    verify(aiGateway)
        .extractTransactionDraft(eq(userId), historyCaptor.capture(), eq("Bún bò Huế 55k"));
    assertThat(historyCaptor.getValue()).containsExactly(clarifyingUser, clarifyingBot);

    assertThat(res.botMessage().confirmedTransactionId()).isNull();
    assertThat(res.botMessage().metadata())
        .containsEntry("draftStatus", "PENDING")
        .containsEntry("type", "EXPENSE")
        .containsEntry("categoryName", "Ẩm thực")
        .containsEntry("walletName", "Thẻ VCB")
        .containsEntry("walletBalanceAfter", null);
    assertThat(res.botMessage().metadata().get("amount").toString()).isEqualTo("55000.00");
    assertThat(currentTurnStub).isNotNull();
  }

  @Test
  @DisplayName(
      "ADD_TRANSACTION safely downgrades hallucinated categoryId or type mismatch to plain clarification")
  void shouldDowngradeHallucinatedDraftSafely() {
    enableTransactionTemplate();
    when(userRepository.findById(userId)).thenReturn(Optional.of(user));
    when(walletRepository.findByUserIdAndIsArchivedFalse(userId)).thenReturn(List.of(vcbWallet));
    when(chatMessageRepository.findRecentByUserIdAndChatMode(
            eq(userId), eq(ChatMode.ADD_TRANSACTION), any(Pageable.class)))
        .thenReturn(List.of());
    when(categoryRepository.findAvailableByIdForUser(salaryCatId, userId))
        .thenReturn(Optional.of(salaryCat)); // INCOME category for EXPENSE draft!
    stubSaveEchoesWithIds();

    when(aiGateway.extractTransactionDraft(eq(userId), any(), eq("Chi 50k")))
        .thenReturn(
            new AiDraftExtractionResult(
                true,
                "Draft",
                TransactionType.EXPENSE,
                new BigDecimal("50000"),
                "Ăn sáng",
                salaryCatId,
                vcbWalletId,
                null));

    SendChatMessageResponse res =
        chatService.sendMessage(
            userId, new SendChatMessageRequest(ChatMode.ADD_TRANSACTION, "Chi 50k"));

    assertThat(res.botMessage().metadata()).isNull();
    assertThat(res.botMessage().content()).isNotBlank();
  }

  @Test
  @DisplayName(
      "updateDraft validates category type match and wallet archive state, updating metadata while keeping PENDING")
  void shouldUpdateDraftOrThrowValidationErrors() {
    UUID msgId = UUID.randomUUID();
    Map<String, Object> pendingMetadata = pendingMetadataMap();
    ChatMessage draftMsg =
        ChatMessage.builder()
            .id(msgId)
            .user(user)
            .sender(ChatSender.BOT)
            .chatMode(ChatMode.ADD_TRANSACTION)
            .content("Draft")
            .metadata(pendingMetadata)
            .build();

    when(chatMessageRepository.findByIdAndUserIdForUpdate(msgId, userId))
        .thenReturn(Optional.of(draftMsg));
    when(walletRepository.findByIdAndUserIdWithProvider(vcbWalletId, userId))
        .thenReturn(Optional.of(vcbWallet));
    when(categoryRepository.findAvailableByIdForUser(foodCatId, userId))
        .thenReturn(Optional.of(foodCat));
    stubSaveEchoesWithIds();

    ChatMessageResponse updated =
        chatService.updateDraft(
            userId,
            msgId,
            new UpdateChatDraftRequest(
                null, new BigDecimal("60000"), null, null, null, "Bún bò thêm giò"));

    assertThat(updated.metadata())
        .containsEntry("draftStatus", "PENDING")
        .containsEntry("note", "Bún bò thêm giò");
    assertThat(updated.metadata().get("amount").toString()).isEqualTo("60000.00");

    // Category type mismatch -> 400 CAT_305
    when(categoryRepository.findAvailableByIdForUser(salaryCatId, userId))
        .thenReturn(Optional.of(salaryCat));
    assertThatThrownBy(
            () ->
                chatService.updateDraft(
                    userId,
                    msgId,
                    new UpdateChatDraftRequest(
                        TransactionType.EXPENSE, null, salaryCatId, null, null, null)))
        .isInstanceOf(BaseAppException.class)
        .satisfies(
            ex ->
                assertThat(((BaseAppException) ex).getErrorCode())
                    .isEqualTo(CategoryErrorCode.CATEGORY_TYPE_MISMATCH));
  }

  @Test
  @DisplayName(
      "confirmTransactionDraft atomically records AI_CHAT tx, sets CONFIRMED metadata, and enforces idempotency (409 CHAT_803)")
  void shouldConfirmDraftAndEnforceGuards() {
    UUID msgId = UUID.randomUUID();
    ChatMessage draftMsg =
        ChatMessage.builder()
            .id(msgId)
            .user(user)
            .sender(ChatSender.BOT)
            .chatMode(ChatMode.ADD_TRANSACTION)
            .content("Draft")
            .metadata(pendingMetadataMap())
            .build();

    Wallet updatedWallet =
        Wallet.builder()
            .id(vcbWalletId)
            .user(user)
            .name("Thẻ VCB")
            .type(WalletType.BANK)
            .balance(new BigDecimal("8420000.00"))
            .isArchived(false)
            .build();
    UUID txId = UUID.randomUUID();
    Transaction recordedTx =
        Transaction.builder()
            .id(txId)
            .wallet(updatedWallet)
            .category(foodCat)
            .type(TransactionType.EXPENSE)
            .amount(new BigDecimal("55000.00"))
            .note("Bún bò Huế")
            .transactionDate(Instant.parse("2026-12-13T05:35:00Z"))
            .source(TransactionSource.AI_CHAT)
            .build();

    when(chatMessageRepository.findByIdAndUserIdForUpdate(msgId, userId))
        .thenReturn(Optional.of(draftMsg));
    when(walletRepository.findByIdAndUserIdWithProvider(vcbWalletId, userId))
        .thenReturn(Optional.of(vcbWallet));
    when(categoryRepository.findAvailableByIdForUser(foodCatId, userId))
        .thenReturn(Optional.of(foodCat));
    when(transactionLedgerService.recordTransaction(
            eq(userId),
            eq(vcbWalletId),
            eq(foodCatId),
            eq(TransactionType.EXPENSE),
            eq(new BigDecimal("55000.00")),
            eq("Bún bò Huế"),
            eq(Instant.parse("2026-12-13T05:35:00Z")),
            eq(TransactionSource.AI_CHAT)))
        .thenReturn(recordedTx);
    stubSaveEchoesWithIds();

    ConfirmChatDraftResponse response =
        chatService.confirmTransactionDraft(
            userId, msgId, new ConfirmChatDraftRequest(null, null, null, null, null, null));

    assertThat(response.walletBalanceAfter()).isEqualByComparingTo(new BigDecimal("8420000.00"));
    assertThat(response.chatMessage().confirmedTransactionId()).isEqualTo(txId);
    assertThat(response.chatMessage().metadata()).containsEntry("draftStatus", "CONFIRMED");
    assertThat(
            new BigDecimal(response.chatMessage().metadata().get("walletBalanceAfter").toString()))
        .isEqualByComparingTo(new BigDecimal("8420000.00"));

    // Second confirm on already-confirmed message -> 409 CHAT_803
    assertThatThrownBy(() -> chatService.confirmTransactionDraft(userId, msgId, null))
        .isInstanceOf(BaseAppException.class)
        .satisfies(
            ex ->
                assertThat(((BaseAppException) ex).getErrorCode())
                    .isEqualTo(ChatErrorCode.CHAT_DRAFT_ALREADY_CONFIRMED));

    // Advisor / user message -> 409 CHAT_802
    UUID advisorMsgId = UUID.randomUUID();
    ChatMessage advisorMsg =
        ChatMessage.builder()
            .id(advisorMsgId)
            .user(user)
            .sender(ChatSender.BOT)
            .chatMode(ChatMode.ADVISOR_RAG)
            .content("Hi")
            .build();
    when(chatMessageRepository.findByIdAndUserIdForUpdate(advisorMsgId, userId))
        .thenReturn(Optional.of(advisorMsg));
    assertThatThrownBy(() -> chatService.confirmTransactionDraft(userId, advisorMsgId, null))
        .isInstanceOf(BaseAppException.class)
        .satisfies(
            ex ->
                assertThat(((BaseAppException) ex).getErrorCode())
                    .isEqualTo(ChatErrorCode.CHAT_DRAFT_NOT_AVAILABLE));

    // Archived wallet -> 409 WALLET_ARCHIVED
    vcbWallet.setArchived(true);
    UUID pending2Id = UUID.randomUUID();
    ChatMessage pending2 =
        ChatMessage.builder()
            .id(pending2Id)
            .user(user)
            .sender(ChatSender.BOT)
            .chatMode(ChatMode.ADD_TRANSACTION)
            .content("Draft")
            .metadata(pendingMetadataMap())
            .build();
    when(chatMessageRepository.findByIdAndUserIdForUpdate(pending2Id, userId))
        .thenReturn(Optional.of(pending2));
    assertThatThrownBy(() -> chatService.confirmTransactionDraft(userId, pending2Id, null))
        .isInstanceOf(BaseAppException.class)
        .satisfies(
            ex ->
                assertThat(((BaseAppException) ex).getErrorCode())
                    .isEqualTo(WalletErrorCode.WALLET_ARCHIVED));
  }

  @Test
  @DisplayName(
      "clearHistory dispatches by optional mode and getMessages/getSuggestions work cleanly")
  void shouldClearHistoryGetMessagesAndSuggestions() {
    when(chatMessageRepository.findHistoryByUserId(eq(userId), eq(ChatMode.ADVISOR_RAG), any()))
        .thenReturn(new PageImpl<>(new ArrayList<>()));
    assertThat(chatService.getMessages(userId, ChatMode.ADVISOR_RAG, -2, 500).getContent())
        .isEmpty();

    chatService.clearHistory(userId, null);
    verify(chatMessageRepository).deleteByUserId(userId);
    verify(chatMessageRepository, never()).deleteByUserIdAndChatMode(any(), any());

    chatService.clearHistory(userId, ChatMode.ADD_TRANSACTION);
    verify(chatMessageRepository).deleteByUserIdAndChatMode(userId, ChatMode.ADD_TRANSACTION);

    when(categoryRepository.searchAvailableForUser(userId, TransactionType.EXPENSE, true, null))
        .thenReturn(List.of(foodCat));
    var suggestions = chatService.getSuggestions(userId);
    assertThat(suggestions.advisorSuggestions()).isNotEmpty();
    assertThat(suggestions.addTransactionSuggestions()).isNotEmpty();
  }

  @Test
  @DisplayName(
      "Does not persist orphan USER message when AI service is unconfigured (503 CHAT_805), and supplies non-blank fallback when assistantMessage is null")
  void shouldFailBeforePersistingUserMessageWhenUnconfiguredAndNormalizeBlankDraftMessage() {
    org.mockito.Mockito.doThrow(new BaseAppException(ChatErrorCode.AI_SERVICE_UNAVAILABLE))
        .when(aiGateway)
        .ensureConfigured();

    assertThatThrownBy(
            () ->
                chatService.sendMessage(
                    userId, new SendChatMessageRequest(ChatMode.ADVISOR_RAG, "Xin chào")))
        .isInstanceOf(BaseAppException.class)
        .satisfies(
            ex ->
                assertThat(((BaseAppException) ex).getErrorCode())
                    .isEqualTo(ChatErrorCode.AI_SERVICE_UNAVAILABLE));

    verify(chatMessageRepository, never()).saveAndFlush(any());

    org.mockito.Mockito.doNothing().when(aiGateway).ensureConfigured();
    enableTransactionTemplate();
    when(userRepository.findById(userId)).thenReturn(Optional.of(user));
    when(walletRepository.findByUserIdAndIsArchivedFalse(userId)).thenReturn(List.of(vcbWallet));
    when(chatMessageRepository.findRecentByUserIdAndChatMode(
            eq(userId), eq(ChatMode.ADD_TRANSACTION), any(Pageable.class)))
        .thenReturn(List.of());
    when(categoryRepository.findAvailableByIdForUser(foodCatId, userId))
        .thenReturn(Optional.of(foodCat));
    when(aiGateway.extractTransactionDraft(eq(userId), any(), eq("Ăn sáng 30k")))
        .thenReturn(
            new AiDraftExtractionResult(
                true,
                null,
                TransactionType.EXPENSE,
                new BigDecimal("30000"),
                "Ăn sáng",
                foodCatId,
                null,
                null));
    stubSaveEchoesWithIds();

    SendChatMessageResponse res =
        chatService.sendMessage(
            userId, new SendChatMessageRequest(ChatMode.ADD_TRANSACTION, "Ăn sáng 30k"));

    assertThat(res.botMessage().content()).isNotBlank();
    assertThat(res.botMessage().metadata()).containsEntry("draftStatus", "PENDING");
  }

  private Map<String, Object> pendingMetadataMap() {
    Map<String, Object> map = new LinkedHashMap<>();
    map.put("draftStatus", "PENDING");
    map.put("type", "EXPENSE");
    map.put("amount", new BigDecimal("55000.00"));
    map.put("note", "Bún bò Huế");
    map.put("categoryId", foodCatId.toString());
    map.put("categoryName", "Ẩm thực");
    map.put("categoryIconUrl", "ic_food");
    map.put("categoryColorCode", "#FF6B35");
    map.put("walletId", vcbWalletId.toString());
    map.put("walletName", "Thẻ VCB");
    map.put("transactionDate", "2026-12-13T05:35:00Z");
    map.put("walletBalanceAfter", null);
    return map;
  }
}
