package com.ninepaws.backend.services.impl;

import com.ninepaws.backend.configs.AiChatProperties;
import com.ninepaws.backend.dtos.chat.AiDraftExtractionResult;
import com.ninepaws.backend.dtos.chat.ChatMessageResponse;
import com.ninepaws.backend.dtos.chat.ChatSuggestionsResponse;
import com.ninepaws.backend.dtos.chat.ConfirmChatDraftRequest;
import com.ninepaws.backend.dtos.chat.ConfirmChatDraftResponse;
import com.ninepaws.backend.dtos.chat.SendChatMessageRequest;
import com.ninepaws.backend.dtos.chat.SendChatMessageResponse;
import com.ninepaws.backend.dtos.chat.UpdateChatDraftRequest;
import com.ninepaws.backend.dtos.transaction.TransactionResponse;
import com.ninepaws.backend.entities.Category;
import com.ninepaws.backend.entities.ChatMessage;
import com.ninepaws.backend.entities.Transaction;
import com.ninepaws.backend.entities.User;
import com.ninepaws.backend.entities.Wallet;
import com.ninepaws.backend.enums.ChatMode;
import com.ninepaws.backend.enums.ChatSender;
import com.ninepaws.backend.enums.TransactionSource;
import com.ninepaws.backend.enums.TransactionType;
import com.ninepaws.backend.exceptions.BaseAppException;
import com.ninepaws.backend.exceptions.error.CategoryErrorCode;
import com.ninepaws.backend.exceptions.error.ChatErrorCode;
import com.ninepaws.backend.exceptions.error.UserErrorCode;
import com.ninepaws.backend.exceptions.error.WalletErrorCode;
import com.ninepaws.backend.repositories.CategoryRepository;
import com.ninepaws.backend.repositories.ChatMessageRepository;
import com.ninepaws.backend.repositories.UserRepository;
import com.ninepaws.backend.repositories.WalletRepository;
import com.ninepaws.backend.services.ChatService;
import com.ninepaws.backend.services.TransactionLedgerService;
import com.ninepaws.backend.utils.MoneyUtils;
import com.ninepaws.backend.utils.PeriodUtils;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Slf4j
@Service
public class ChatServiceImpl implements ChatService {

  private static final int MAX_PAGE_SIZE = 100;
  private static final int MAX_NOTE_LENGTH = 255;
  private static final BigDecimal MIN_AMOUNT = new BigDecimal("0.01");
  private static final BigDecimal MAX_AMOUNT = new BigDecimal("9999999999999999.99");

  private static final String DRAFT_STATUS_PENDING = "PENDING";
  private static final String DRAFT_STATUS_CONFIRMED = "CONFIRMED";

  private static final String NO_ACTIVE_WALLET_MSG =
      "Bạn chưa có ví thanh toán nào đang hoạt động. Hãy tạo ít nhất 1 ví trước để Miu Miu giúp bạn ghi sổ nha!";
  private static final String INVALID_EXTRACTION_CLARIFICATION_MSG =
      "Miu Miu chưa xác nhận được danh mục, số tiền hoặc ví hợp lệ cho giao dịch này. Bạn nói rõ hơn giúp Miu Miu (số tiền, khoản thu/chi, danh mục và ví) nhé!";
  private static final String INVALID_WALLET_CLARIFICATION_MSG =
      "Ví thanh toán được chọn không tồn tại hoặc đã bị lưu trữ. Bạn muốn dùng ví nào để thanh toán nha?";

  private final ChatMessageRepository chatMessageRepository;
  private final UserRepository userRepository;
  private final WalletRepository walletRepository;
  private final CategoryRepository categoryRepository;
  private final TransactionLedgerService transactionLedgerService;
  private final ChatRateLimiter chatRateLimiter;
  private final MiuMiuAiGateway aiGateway;
  private final TransactionTemplate transactionTemplate;
  private final AiChatProperties aiChatProperties;
  private final Clock clock;

  private record SendPrepResult(
      ChatMessage userMessage,
      ChatMessage shortCircuitBotMessage,
      List<ChatMessage> recentHistory) {}

  private record ValidatedBotDraft(String content, Map<String, Object> metadata) {}

  private record ResolvedDraftValues(
      TransactionType type,
      BigDecimal amount,
      String note,
      Category category,
      Wallet wallet,
      Instant transactionDate) {}

  @Autowired
  public ChatServiceImpl(
      ChatMessageRepository chatMessageRepository,
      UserRepository userRepository,
      WalletRepository walletRepository,
      CategoryRepository categoryRepository,
      TransactionLedgerService transactionLedgerService,
      ChatRateLimiter chatRateLimiter,
      MiuMiuAiGateway aiGateway,
      TransactionTemplate transactionTemplate,
      AiChatProperties aiChatProperties) {
    this(
        chatMessageRepository,
        userRepository,
        walletRepository,
        categoryRepository,
        transactionLedgerService,
        chatRateLimiter,
        aiGateway,
        transactionTemplate,
        aiChatProperties,
        Clock.system(PeriodUtils.BUSINESS_ZONE));
  }

  public ChatServiceImpl(
      ChatMessageRepository chatMessageRepository,
      UserRepository userRepository,
      WalletRepository walletRepository,
      CategoryRepository categoryRepository,
      TransactionLedgerService transactionLedgerService,
      ChatRateLimiter chatRateLimiter,
      MiuMiuAiGateway aiGateway,
      TransactionTemplate transactionTemplate,
      AiChatProperties aiChatProperties,
      Clock clock) {
    this.chatMessageRepository = chatMessageRepository;
    this.userRepository = userRepository;
    this.walletRepository = walletRepository;
    this.categoryRepository = categoryRepository;
    this.transactionLedgerService = transactionLedgerService;
    this.chatRateLimiter = chatRateLimiter;
    this.aiGateway = aiGateway;
    this.transactionTemplate = transactionTemplate;
    this.aiChatProperties = aiChatProperties;
    this.clock = clock != null ? clock : Clock.system(PeriodUtils.BUSINESS_ZONE);
  }

  @Override
  @Transactional(readOnly = true)
  public Page<ChatMessageResponse> getMessages(UUID userId, ChatMode mode, int page, int size) {
    int safePage = Math.max(0, page);
    int safeSize = Math.min(Math.max(1, size), MAX_PAGE_SIZE);
    return chatMessageRepository
        .findHistoryByUserId(userId, mode, PageRequest.of(safePage, safeSize))
        .map(ChatMessageResponse::from);
  }

  @Override
  public SendChatMessageResponse sendMessage(UUID userId, SendChatMessageRequest request) {
    chatRateLimiter.enforceWithinLimit(userId);
    aiGateway.ensureConfigured();
    String content = request.content().trim();
    ChatMode mode = request.chatMode();

    SendPrepResult prep =
        Objects.requireNonNull(
            transactionTemplate.execute(status -> prepareUserMessageTx(userId, mode, content)));

    if (prep.shortCircuitBotMessage() != null) {
      return new SendChatMessageResponse(
          ChatMessageResponse.from(prep.userMessage()),
          ChatMessageResponse.from(prep.shortCircuitBotMessage()));
    }

    if (mode == ChatMode.ADVISOR_RAG) {
      MiuMiuAiGateway.AdvisorReply reply =
          aiGateway.askAdvisor(userId, prep.recentHistory(), content);
      ChatMessage savedBot =
          transactionTemplate.execute(
              status -> {
                User user = findUserOrThrow(userId);
                Map<String, Object> metadata =
                    (reply.advice() != null && !reply.advice().isBlank())
                        ? Map.of("advice", reply.advice())
                        : null;
                return chatMessageRepository.saveAndFlush(
                    ChatMessage.builder()
                        .user(user)
                        .sender(ChatSender.BOT)
                        .chatMode(ChatMode.ADVISOR_RAG)
                        .content(reply.content())
                        .metadata(metadata)
                        .build());
              });
      return new SendChatMessageResponse(
          ChatMessageResponse.from(prep.userMessage()), ChatMessageResponse.from(savedBot));
    }

    AiDraftExtractionResult extraction =
        aiGateway.extractTransactionDraft(userId, prep.recentHistory(), content);

    ChatMessage savedBot =
        transactionTemplate.execute(
            status -> {
              User user = findUserOrThrow(userId);
              ValidatedBotDraft validated = validateExtractedDraft(userId, extraction);
              return chatMessageRepository.saveAndFlush(
                  ChatMessage.builder()
                      .user(user)
                      .sender(ChatSender.BOT)
                      .chatMode(ChatMode.ADD_TRANSACTION)
                      .content(validated.content())
                      .metadata(validated.metadata())
                      .build());
            });

    return new SendChatMessageResponse(
        ChatMessageResponse.from(prep.userMessage()), ChatMessageResponse.from(savedBot));
  }

  @Override
  @Transactional
  public ChatMessageResponse updateDraft(
      UUID userId, UUID messageId, UpdateChatDraftRequest request) {
    ChatMessage message = loadMutableDraftMessageOrThrow(userId, messageId);
    ResolvedDraftValues resolved =
        resolveAndValidateDraftFields(
            userId,
            message.getMetadata(),
            request != null ? request.type() : null,
            request != null ? request.amount() : null,
            request != null ? request.categoryId() : null,
            request != null ? request.walletId() : null,
            request != null ? request.transactionDate() : null,
            request != null ? request.note() : null);

    message.setMetadata(
        toDraftMetadataMap(
            DRAFT_STATUS_PENDING,
            resolved.type(),
            resolved.amount(),
            resolved.note(),
            resolved.category(),
            resolved.wallet(),
            resolved.transactionDate(),
            null));
    ChatMessage saved = chatMessageRepository.saveAndFlush(message);
    return ChatMessageResponse.from(saved);
  }

  @Override
  @Transactional
  public ConfirmChatDraftResponse confirmTransactionDraft(
      UUID userId, UUID messageId, ConfirmChatDraftRequest request) {
    ChatMessage message = loadMutableDraftMessageOrThrow(userId, messageId);
    ResolvedDraftValues resolved =
        resolveAndValidateDraftFields(
            userId,
            message.getMetadata(),
            request != null ? request.type() : null,
            request != null ? request.amount() : null,
            request != null ? request.categoryId() : null,
            request != null ? request.walletId() : null,
            request != null ? request.transactionDate() : null,
            request != null ? request.note() : null);

    Transaction tx =
        transactionLedgerService.recordTransaction(
            userId,
            resolved.wallet().getId(),
            resolved.category().getId(),
            resolved.type(),
            resolved.amount(),
            resolved.note(),
            resolved.transactionDate(),
            TransactionSource.AI_CHAT);

    BigDecimal balanceAfter = tx.getWallet().getBalance();
    message.setConfirmedTransaction(tx);
    message.setMetadata(
        toDraftMetadataMap(
            DRAFT_STATUS_CONFIRMED,
            tx.getType(),
            tx.getAmount(),
            tx.getNote(),
            tx.getCategory(),
            tx.getWallet(),
            tx.getTransactionDate(),
            balanceAfter));
    ChatMessage savedMessage = chatMessageRepository.saveAndFlush(message);

    return new ConfirmChatDraftResponse(
        ChatMessageResponse.from(savedMessage), TransactionResponse.from(tx), balanceAfter);
  }

  @Override
  @Transactional
  public void clearHistory(UUID userId, ChatMode mode) {
    if (mode == null) {
      chatMessageRepository.deleteByUserId(userId);
    } else {
      chatMessageRepository.deleteByUserIdAndChatMode(userId, mode);
    }
  }

  @Override
  @Transactional(readOnly = true)
  public ChatSuggestionsResponse getSuggestions(UUID userId) {
    List<Category> popularExpenses =
        categoryRepository.searchAvailableForUser(userId, TransactionType.EXPENSE, true, null);
    String topCategoryName =
        (popularExpenses != null && !popularExpenses.isEmpty())
            ? popularExpenses.get(0).getName()
            : "Ăn uống";

    List<String> advisorSuggestions =
        List.of(
            "Tháng này mình tiêu nhóm " + topCategoryName + " bao nhiêu rồi Miu Miu?",
            "Ngân sách tháng này còn lại bao nhiêu và nên tiêu mỗi ngày thế nào?",
            "Tổng số dư các ví và heo đất của mình hiện tại là bao nhiêu?",
            "Gần đây mình có khoản định kỳ hoặc hóa đơn chia tiền nào chưa thu không?");

    List<String> addTransactionSuggestions =
        List.of(
            "Trưa nay ăn bún bò Huế 55k thanh toán bằng ví mặc định",
            "Mua cà phê sáng 35k tiền mặt",
            "Nhận lương tháng này 15tr vào tài khoản ngân hàng",
            "Đổ xăng 70k chiều nay");

    return new ChatSuggestionsResponse(advisorSuggestions, addTransactionSuggestions);
  }

  private SendPrepResult prepareUserMessageTx(UUID userId, ChatMode mode, String content) {
    User user = findUserOrThrow(userId);
    ChatMessage userMessage =
        chatMessageRepository.saveAndFlush(
            ChatMessage.builder()
                .user(user)
                .sender(ChatSender.USER)
                .chatMode(mode)
                .content(content)
                .build());

    if (mode == ChatMode.ADD_TRANSACTION
        && walletRepository.findByUserIdAndIsArchivedFalse(userId).isEmpty()) {
      ChatMessage botShortCircuit =
          chatMessageRepository.saveAndFlush(
              ChatMessage.builder()
                  .user(user)
                  .sender(ChatSender.BOT)
                  .chatMode(ChatMode.ADD_TRANSACTION)
                  .content(NO_ACTIVE_WALLET_MSG)
                  .metadata(null)
                  .build());
      return new SendPrepResult(userMessage, botShortCircuit, List.of());
    }

    int limit = Math.max(1, aiChatProperties.getHistoryLimit());
    List<ChatMessage> descHistory =
        chatMessageRepository.findRecentByUserIdAndChatMode(
            userId, mode, PageRequest.of(0, limit + 1));
    List<ChatMessage> isolated =
        extractIsolatedHistory(descHistory, userMessage.getId(), mode, limit);
    return new SendPrepResult(userMessage, null, isolated);
  }

  private List<ChatMessage> extractIsolatedHistory(
      List<ChatMessage> descHistory, UUID excludeMessageId, ChatMode mode, int limit) {
    if (descHistory == null || descHistory.isEmpty()) {
      return List.of();
    }
    List<ChatMessage> chronological = new ArrayList<>();
    for (ChatMessage msg : descHistory) {
      if (msg == null || Objects.equals(msg.getId(), excludeMessageId)) {
        continue;
      }
      if (mode == ChatMode.ADD_TRANSACTION
          && msg.getSender() == ChatSender.BOT
          && (msg.getConfirmedTransaction() != null
              || isConfirmedDraftMetadata(msg.getMetadata()))) {
        break;
      }
      chronological.add(msg);
      if (chronological.size() >= limit) {
        break;
      }
    }
    Collections.reverse(chronological);
    return chronological;
  }

  private ValidatedBotDraft validateExtractedDraft(UUID userId, AiDraftExtractionResult ext) {
    if (ext == null || !ext.readyForDraft()) {
      String msg =
          ext != null && ext.assistantMessage() != null && !ext.assistantMessage().isBlank()
              ? ext.assistantMessage()
              : INVALID_EXTRACTION_CLARIFICATION_MSG;
      return new ValidatedBotDraft(msg, null);
    }

    if (ext.type() == null || !isValidMonetaryAmount(ext.amount()) || ext.categoryId() == null) {
      return new ValidatedBotDraft(INVALID_EXTRACTION_CLARIFICATION_MSG, null);
    }

    Category category =
        categoryRepository.findAvailableByIdForUser(ext.categoryId(), userId).orElse(null);
    if (category == null || category.getType() != ext.type()) {
      return new ValidatedBotDraft(INVALID_EXTRACTION_CLARIFICATION_MSG, null);
    }

    Wallet wallet;
    if (ext.walletId() != null) {
      wallet =
          walletRepository.findByIdAndUserIdAndIsArchivedFalse(ext.walletId(), userId).orElse(null);
      if (wallet == null) {
        return new ValidatedBotDraft(INVALID_WALLET_CLARIFICATION_MSG, null);
      }
    } else {
      wallet = resolveDefaultOrFirstActiveWallet(userId);
      if (wallet == null) {
        return new ValidatedBotDraft(NO_ACTIVE_WALLET_MSG, null);
      }
    }

    Instant txDate = parseIsoOrDefault(ext.transactionDateIso(), Instant.now(clock));
    String note = normalizeNote(ext.note());
    Map<String, Object> metadata =
        toDraftMetadataMap(
            DRAFT_STATUS_PENDING,
            ext.type(),
            MoneyUtils.scale(ext.amount()),
            note,
            category,
            wallet,
            txDate,
            null);
    String assistantMessage =
        (ext.assistantMessage() != null && !ext.assistantMessage().isBlank())
            ? ext.assistantMessage()
            : "Miu Miu đã bóc tách xong giao dịch, bạn kiểm tra lại nha!";
    return new ValidatedBotDraft(assistantMessage, metadata);
  }

  private Wallet resolveDefaultOrFirstActiveWallet(UUID userId) {
    List<Wallet> active = walletRepository.findByUserIdAndIsArchivedFalse(userId);
    if (active == null || active.isEmpty()) {
      return null;
    }
    return active.stream().filter(Wallet::isDefault).findFirst().orElse(active.get(0));
  }

  private ChatMessage loadMutableDraftMessageOrThrow(UUID userId, UUID messageId) {
    ChatMessage message =
        chatMessageRepository
            .findByIdAndUserIdForUpdate(messageId, userId)
            .orElseThrow(() -> new BaseAppException(ChatErrorCode.CHAT_MESSAGE_NOT_FOUND));

    if (message.getSender() != ChatSender.BOT
        || message.getChatMode() != ChatMode.ADD_TRANSACTION
        || message.getMetadata() == null
        || message.getMetadata().isEmpty()) {
      throw new BaseAppException(ChatErrorCode.CHAT_DRAFT_NOT_AVAILABLE);
    }

    if (message.getConfirmedTransaction() != null
        || isConfirmedDraftMetadata(message.getMetadata())) {
      throw new BaseAppException(ChatErrorCode.CHAT_DRAFT_ALREADY_CONFIRMED);
    }

    return message;
  }

  private ResolvedDraftValues resolveAndValidateDraftFields(
      UUID userId,
      Map<String, Object> existingMeta,
      TransactionType reqType,
      BigDecimal reqAmount,
      UUID reqCategoryId,
      UUID reqWalletId,
      Instant reqDate,
      String reqNote) {

    TransactionType type =
        reqType != null
            ? reqType
            : parseMetadataEnum(existingMeta.get("type"), TransactionType.class);
    BigDecimal amount =
        reqAmount != null ? reqAmount : parseMetadataBigDecimal(existingMeta.get("amount"));
    UUID categoryId =
        reqCategoryId != null ? reqCategoryId : parseMetadataUuid(existingMeta.get("categoryId"));
    UUID walletId =
        reqWalletId != null ? reqWalletId : parseMetadataUuid(existingMeta.get("walletId"));
    Instant txDate =
        reqDate != null
            ? reqDate
            : parseIsoOrDefault(asString(existingMeta.get("transactionDate")), Instant.now(clock));
    String note =
        reqNote != null
            ? normalizeNote(reqNote)
            : normalizeNote(asString(existingMeta.get("note")));

    if (type == null || !isValidMonetaryAmount(amount) || categoryId == null || walletId == null) {
      throw new BaseAppException(ChatErrorCode.CHAT_DRAFT_INVALID);
    }

    Wallet wallet =
        walletRepository
            .findByIdAndUserIdWithProvider(walletId, userId)
            .orElseThrow(() -> new BaseAppException(WalletErrorCode.WALLET_NOT_FOUND));
    if (wallet.isArchived()) {
      throw new BaseAppException(WalletErrorCode.WALLET_ARCHIVED);
    }

    Category category =
        categoryRepository
            .findAvailableByIdForUser(categoryId, userId)
            .orElseThrow(() -> new BaseAppException(CategoryErrorCode.CATEGORY_NOT_FOUND));
    if (category.getType() != type) {
      throw new BaseAppException(CategoryErrorCode.CATEGORY_TYPE_MISMATCH);
    }

    return new ResolvedDraftValues(type, MoneyUtils.scale(amount), note, category, wallet, txDate);
  }

  private Map<String, Object> toDraftMetadataMap(
      String draftStatus,
      TransactionType type,
      BigDecimal amount,
      String note,
      Category category,
      Wallet wallet,
      Instant transactionDate,
      BigDecimal walletBalanceAfter) {
    Map<String, Object> map = new LinkedHashMap<>();
    map.put("draftStatus", draftStatus);
    map.put("type", type.name());
    map.put("amount", MoneyUtils.scale(amount));
    map.put("note", note);
    map.put("categoryId", category.getId().toString());
    map.put("categoryName", category.getName());
    map.put("categoryIconUrl", category.getIconUrl());
    map.put("categoryColorCode", category.getColorCode());
    map.put("walletId", wallet.getId().toString());
    map.put("walletName", wallet.getName());
    map.put("transactionDate", transactionDate.toString());
    map.put(
        "walletBalanceAfter",
        walletBalanceAfter != null ? MoneyUtils.scale(walletBalanceAfter) : null);
    return map;
  }

  private User findUserOrThrow(UUID userId) {
    return userRepository
        .findById(userId)
        .orElseThrow(() -> new BaseAppException(UserErrorCode.USER_NOT_FOUND));
  }

  private boolean isConfirmedDraftMetadata(Map<String, Object> metadata) {
    return metadata != null && DRAFT_STATUS_CONFIRMED.equals(metadata.get("draftStatus"));
  }

  private boolean isValidMonetaryAmount(BigDecimal amount) {
    return amount != null
        && amount.compareTo(MIN_AMOUNT) >= 0
        && amount.compareTo(MAX_AMOUNT) <= 0
        && amount.stripTrailingZeros().scale() <= 2;
  }

  private Instant parseIsoOrDefault(String raw, Instant fallback) {
    if (raw == null || raw.isBlank()) {
      return fallback;
    }
    String trimmed = raw.trim();
    try {
      return Instant.parse(trimmed);
    } catch (RuntimeException ignored) {
    }
    try {
      return OffsetDateTime.parse(trimmed).toInstant();
    } catch (RuntimeException ignored) {
    }
    try {
      return LocalDateTime.parse(trimmed).atZone(PeriodUtils.BUSINESS_ZONE).toInstant();
    } catch (RuntimeException ex) {
      return fallback;
    }
  }

  private String normalizeNote(String note) {
    if (note == null) {
      return null;
    }
    String trimmed = note.trim();
    if (trimmed.isEmpty()) {
      return null;
    }
    return trimmed.length() > MAX_NOTE_LENGTH ? trimmed.substring(0, MAX_NOTE_LENGTH) : trimmed;
  }

  private <E extends Enum<E>> E parseMetadataEnum(Object val, Class<E> enumType) {
    if (val == null) {
      return null;
    }
    if (enumType.isInstance(val)) {
      return enumType.cast(val);
    }
    try {
      return Enum.valueOf(enumType, val.toString().trim().toUpperCase(Locale.ROOT));
    } catch (IllegalArgumentException ex) {
      return null;
    }
  }

  private BigDecimal parseMetadataBigDecimal(Object val) {
    if (val == null) {
      return null;
    }
    if (val instanceof BigDecimal bd) {
      return bd;
    }
    try {
      return new BigDecimal(val.toString().trim());
    } catch (NumberFormatException ex) {
      return null;
    }
  }

  private UUID parseMetadataUuid(Object val) {
    if (val == null) {
      return null;
    }
    if (val instanceof UUID id) {
      return id;
    }
    try {
      return UUID.fromString(val.toString().trim());
    } catch (IllegalArgumentException ex) {
      return null;
    }
  }

  private String asString(Object val) {
    return val != null ? val.toString() : null;
  }
}
