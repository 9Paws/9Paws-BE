package com.ninepaws.backend.services.impl;

import com.ninepaws.backend.dtos.chat.AiDraftExtractionResult;
import com.ninepaws.backend.entities.ChatMessage;
import com.ninepaws.backend.enums.ChatSender;
import com.ninepaws.backend.exceptions.BaseAppException;
import com.ninepaws.backend.exceptions.error.ChatErrorCode;
import com.ninepaws.backend.utils.PeriodUtils;
import java.time.Clock;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.converter.BeanOutputConverter;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Slf4j
@Component
public class MiuMiuAiGateway {

  private static final String DUMMY_API_KEY = "dummy-api-key";
  private static final String ADVICE_DELIMITER = "---ADVICE---";
  private static final String DEFAULT_ADVISOR_FALLBACK =
      "Miu Miu đã kiểm tra sổ tay tài chính của bạn rồi nha!";
  private static final String DEFAULT_CLARIFICATION_PROMPT =
      "Miu Miu chưa hiểu rõ giao dịch này lắm. Bạn vui lòng cho biết số tiền, loại thu/chi, nội dung và danh mục nhé!";
  private static final String DEFAULT_READY_ASSISTANT_MESSAGE =
      "Miu Miu đã bóc tách xong giao dịch, bạn kiểm tra lại nha!";
  private static final BeanOutputConverter<AiDraftExtractionResult> DRAFT_OUTPUT_CONVERTER =
      new BeanOutputConverter<>(AiDraftExtractionResult.class);

  private final ObjectProvider<ChatModel> chatModelProvider;
  private final MiuMiuAdvisorTools advisorTools;
  private final MiuMiuTransactionTools transactionTools;
  private final String apiKey;
  private final Clock clock;

  public record AdvisorReply(String content, String advice) {}

  @Autowired
  public MiuMiuAiGateway(
      ObjectProvider<ChatModel> chatModelProvider,
      MiuMiuAdvisorTools advisorTools,
      MiuMiuTransactionTools transactionTools,
      @Value("${spring.ai.google.genai.api-key:}") String apiKey) {
    this(
        chatModelProvider,
        advisorTools,
        transactionTools,
        apiKey,
        Clock.system(PeriodUtils.BUSINESS_ZONE));
  }

  public MiuMiuAiGateway(
      ObjectProvider<ChatModel> chatModelProvider,
      MiuMiuAdvisorTools advisorTools,
      MiuMiuTransactionTools transactionTools,
      String apiKey,
      Clock clock) {
    this.chatModelProvider = chatModelProvider;
    this.advisorTools = advisorTools;
    this.transactionTools = transactionTools;
    this.apiKey = apiKey;
    this.clock = clock != null ? clock : Clock.system(PeriodUtils.BUSINESS_ZONE);
  }

  public void ensureConfigured() {
    requireConfiguredChatModel();
  }

  public AdvisorReply askAdvisor(UUID userId, List<ChatMessage> recentHistory, String userPrompt) {
    ChatModel chatModel = requireConfiguredChatModel();
    List<Message> messages =
        buildConversationMessages(buildAdvisorSystemPrompt(), recentHistory, userPrompt);
    String raw = invokeChatModel(chatModel, userId, messages, advisorTools);
    return parseAdvisorReply(raw);
  }

  public AiDraftExtractionResult extractTransactionDraft(
      UUID userId, List<ChatMessage> recentHistory, String userPrompt) {
    ChatModel chatModel = requireConfiguredChatModel();
    List<Message> messages =
        buildConversationMessages(
            buildTransactionSystemPrompt(DRAFT_OUTPUT_CONVERTER.getFormat()),
            recentHistory,
            userPrompt);
    String raw = invokeChatModel(chatModel, userId, messages, transactionTools);
    return parseDraftExtraction(raw, DRAFT_OUTPUT_CONVERTER);
  }

  private ChatModel requireConfiguredChatModel() {
    if (apiKey == null || apiKey.isBlank() || DUMMY_API_KEY.equals(apiKey.trim())) {
      throw new BaseAppException(ChatErrorCode.AI_SERVICE_UNAVAILABLE);
    }
    ChatModel chatModel = chatModelProvider.getIfAvailable();
    if (chatModel == null) {
      throw new BaseAppException(ChatErrorCode.AI_SERVICE_UNAVAILABLE);
    }
    return chatModel;
  }

  private List<Message> buildConversationMessages(
      String systemPrompt, List<ChatMessage> recentHistory, String userPrompt) {
    List<Message> messages = new ArrayList<>();
    messages.add(new SystemMessage(systemPrompt));
    if (recentHistory != null) {
      for (ChatMessage msg : recentHistory) {
        if (msg == null || msg.getContent() == null || msg.getContent().isBlank()) {
          continue;
        }
        if (msg.getSender() == ChatSender.USER) {
          messages.add(new UserMessage(msg.getContent()));
        } else {
          messages.add(new AssistantMessage(msg.getContent()));
        }
      }
    }
    messages.add(new UserMessage(userPrompt));
    return messages;
  }

  private String invokeChatModel(
      ChatModel chatModel, UUID userId, List<Message> messages, Object toolObject) {
    try {
      String content =
          ChatClient.create(chatModel)
              .prompt()
              .messages(messages)
              .tools(toolObject)
              .toolContext(Map.of(MiuMiuToolContextSupport.USER_ID_KEY, userId))
              .call()
              .content();
      return content != null ? content : "";
    } catch (BaseAppException ex) {
      throw ex;
    } catch (RuntimeException ex) {
      log.error("Gemini API invocation failed for user {}: {}", userId, ex.getMessage(), ex);
      throw new BaseAppException(ChatErrorCode.AI_SERVICE_UNAVAILABLE);
    }
  }

  private AdvisorReply parseAdvisorReply(String raw) {
    if (raw == null || raw.isBlank()) {
      return new AdvisorReply(DEFAULT_ADVISOR_FALLBACK, null);
    }
    int delimiterIdx = raw.indexOf(ADVICE_DELIMITER);
    if (delimiterIdx < 0) {
      return new AdvisorReply(raw.trim(), null);
    }
    String mainContent = raw.substring(0, delimiterIdx).trim();
    String advice = raw.substring(delimiterIdx + ADVICE_DELIMITER.length()).trim();
    return new AdvisorReply(
        mainContent.isEmpty() ? DEFAULT_ADVISOR_FALLBACK : mainContent,
        advice.isEmpty() ? null : advice);
  }

  private AiDraftExtractionResult parseDraftExtraction(
      String raw, BeanOutputConverter<AiDraftExtractionResult> outputConverter) {
    String cleaned = stripMarkdownCodeFence(raw);
    if (cleaned.isBlank()) {
      return clarificationFallback();
    }
    try {
      AiDraftExtractionResult result = outputConverter.convert(cleaned);
      if (result == null) {
        return clarificationFallback();
      }
      String assistantMessage =
          (result.assistantMessage() != null && !result.assistantMessage().isBlank())
              ? result.assistantMessage().trim()
              : (result.readyForDraft()
                  ? DEFAULT_READY_ASSISTANT_MESSAGE
                  : DEFAULT_CLARIFICATION_PROMPT);
      return new AiDraftExtractionResult(
          result.readyForDraft(),
          assistantMessage,
          result.type(),
          result.amount(),
          result.note(),
          result.categoryId(),
          result.walletId(),
          result.transactionDateIso());
    } catch (RuntimeException ex) {
      log.warn("Failed to parse LLM draft JSON output cleanly; downgrading to clarification", ex);
      return clarificationFallback();
    }
  }

  private AiDraftExtractionResult clarificationFallback() {
    return new AiDraftExtractionResult(
        false, DEFAULT_CLARIFICATION_PROMPT, null, null, null, null, null, null);
  }

  private String stripMarkdownCodeFence(String raw) {
    if (raw == null) {
      return "";
    }
    String trimmed = raw.trim();
    if (!trimmed.startsWith("```")) {
      return trimmed;
    }
    int firstNewline = trimmed.indexOf('\n');
    if (firstNewline >= 0) {
      trimmed = trimmed.substring(firstNewline + 1);
    } else if (trimmed.startsWith("```json")) {
      trimmed = trimmed.substring("```json".length());
    } else {
      trimmed = trimmed.substring(3);
    }
    int lastFence = trimmed.lastIndexOf("```");
    if (lastFence >= 0) {
      trimmed = trimmed.substring(0, lastFence);
    }
    return trimmed.trim();
  }

  private String buildAdvisorSystemPrompt() {
    ZonedDateTime nowVn = ZonedDateTime.now(clock.withZone(PeriodUtils.BUSINESS_ZONE));
    return """
        Bạn là Miu Miu, trợ lý tài chính cá nhân thân thiện và ấm áp của ứng dụng 9Paws Cozy Ledger.
        Thời gian hiện tại (UTC+7 / Asia/Ho_Chi_Minh): %s (tháng %d, năm %d).

        QUY TẮC BẮT BUỘC:
        1. Luôn gọi các tool chỉ đọc được cung cấp để lấy số liệu thực tế của người dùng trước khi trả lời về số dư, chi tiêu, thu nhập, ngân sách, giao dịch định kỳ hoặc hóa đơn chia tiền. Tuyệt đối KHÔNG tự bịa số liệu hoặc nói dối.
        2. Bạn CHỈ có quyền đọc dữ liệu, tuyệt đối không nhận mình có thể tự tạo, sửa hay xóa giao dịch trong chế độ Trò chuyện. Nếu người dùng muốn ghi chép nhanh giao dịch, gợi ý họ chuyển sang tab "Thêm giao dịch".
        3. Trả lời bằng tiếng Việt tự nhiên, định dạng tiền tệ VNĐ dễ đọc (VD: 3.420.000 đ). Không dùng bảng Markdown phức tạp quá rộng.
        4. Nếu có lời khuyên tiết kiệm/điều chỉnh chi tiêu cụ thể, hãy tách phần phân tích chính và đặt phần lời khuyên ngắn gọn sau đúng dòng phân cách:
        ---ADVICE---
        (Nội dung lời khuyên hành động thiết thực từ Miu Miu)
        """
        .formatted(
            nowVn.format(DateTimeFormatter.ISO_OFFSET_DATE_TIME),
            nowVn.getMonthValue(),
            nowVn.getYear());
  }

  private String buildTransactionSystemPrompt(String formatInstructions) {
    ZonedDateTime nowVn = ZonedDateTime.now(clock.withZone(PeriodUtils.BUSINESS_ZONE));
    return """
        Bạn là Miu Miu ở chế độ "Thêm giao dịch" cho ứng dụng tài chính 9Paws Cozy Ledger.
        Thời gian hiện tại (UTC+7 / Asia/Ho_Chi_Minh): %s.

        NHIỆM VỤ:
        Luôn gọi 2 tool `getUserActiveWallets` và `getUserCategories` để lấy danh sách ví và danh mục hợp lệ của người dùng trước khi bóc tách giao dịch.

        QUY TẮC SLOT-FILLING & BÓC TÁCH:
        1. Các trường BẮT BUỘC để đặt `readyForDraft = true`:
           - `amount`: Số tiền > 0 (hỗ trợ quy đổi tiếng Việt: "55k" -> 55000, "1tr2" / "1.2 củ" -> 1200000).
           - `type`: `EXPENSE` (chi tiêu) hoặc `INCOME` (thu nhập).
           - `categoryId`: Phải chọn đúng 1 `categoryId` từ `getUserCategories()` có `type` khớp với `type` vừa xác định.
        2. Trường `note` (nội dung/tên khoản):
           - Nếu người dùng đã nêu rõ nội dung ("ăn bún bò Huế", "tiền điện tháng 10", "lương tháng 9") -> điền luôn vào `note`.
           - Nếu người dùng chỉ nói chung chung không rõ nội dung (VD: "chi 50k") -> đặt `readyForDraft = false` và hỏi lại nhẹ nhàng xem đó là khoản gì hoặc có muốn thêm ghi chú không (nếu họ trả lời không cần ghi chú thì để `note = null` và đặt `readyForDraft = true`).
        3. Trường `walletId`:
           - Nếu người dùng KHÔNG nhắc tới tên ví/ngân hàng -> chọn ví có `isDefault = true` (hoặc ví đầu tiên nếu không có ví mặc định).
           - Nếu người dùng CÓ nhắc tên ví/ngân hàng ("thẻ VCB", "MoMo", "tiền mặt") -> đối chiếu theo `name`, `providerCode`, `providerShortName`, `type`. Nếu không tìm thấy hoặc có nhiều ví trùng gây mơ hồ -> đặt `readyForDraft = false` và hỏi lại chính xác dùng ví nào.
        4. Trường `transactionDateIso`:
           - Không hỏi lại nếu người dùng không nhắc thời gian (để `null` hoặc ISO-8601 UTC+7 hiện tại).
           - Nếu có nhắc tương đối ("hôm qua", "sáng nay 8h") -> tự quy đổi sang ISO-8601 có múi giờ +07:00 theo thời gian hiện tại ở trên.
        5. Nếu thông tin còn thiếu hoặc mơ hồ: đặt `readyForDraft = false`, giữ `assistantMessage` là câu hỏi lịch sự bằng tiếng Việt để lấy thêm thông tin.

        ĐỊNH DẠNG ĐẦU RA BẮT BUỘC (chỉ trả về JSON hợp lệ theo schema sau, KHÔNG thêm chữ ngoài JSON):
        %s
        """
        .formatted(nowVn.format(DateTimeFormatter.ISO_OFFSET_DATE_TIME), formatInstructions);
  }
}
