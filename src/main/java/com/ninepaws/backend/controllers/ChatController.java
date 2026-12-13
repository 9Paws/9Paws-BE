package com.ninepaws.backend.controllers;

import com.ninepaws.backend.dtos.chat.ChatMessageResponse;
import com.ninepaws.backend.dtos.chat.ChatSuggestionsResponse;
import com.ninepaws.backend.dtos.chat.ConfirmChatDraftRequest;
import com.ninepaws.backend.dtos.chat.ConfirmChatDraftResponse;
import com.ninepaws.backend.dtos.chat.SendChatMessageRequest;
import com.ninepaws.backend.dtos.chat.SendChatMessageResponse;
import com.ninepaws.backend.dtos.chat.UpdateChatDraftRequest;
import com.ninepaws.backend.dtos.response.base.PageResponse;
import com.ninepaws.backend.dtos.response.base.SingleResponse;
import com.ninepaws.backend.dtos.response.base.SuccessResponse;
import com.ninepaws.backend.enums.ChatMode;
import com.ninepaws.backend.security.SecurityUtils;
import com.ninepaws.backend.services.ChatService;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/chat")
@RequiredArgsConstructor
public class ChatController extends AbstractBaseController {

  private final ChatService chatService;

  @GetMapping("/messages")
  public ResponseEntity<SingleResponse<PageResponse<ChatMessageResponse>>> getMessages(
      @RequestParam(required = false) ChatMode mode,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size) {
    UUID currentUserId = SecurityUtils.getCurrentUserId();
    return successPage(
        chatService.getMessages(currentUserId, mode, page, size),
        "Lấy lịch sử trò chuyện cùng Miu Miu thành công");
  }

  @PostMapping("/messages")
  public ResponseEntity<SingleResponse<SendChatMessageResponse>> sendMessage(
      @Valid @RequestBody SendChatMessageRequest request) {
    UUID currentUserId = SecurityUtils.getCurrentUserId();
    return created(
        chatService.sendMessage(currentUserId, request), "Gửi tin nhắn cho Miu Miu thành công");
  }

  @PatchMapping("/messages/{messageId}/draft")
  public ResponseEntity<SingleResponse<ChatMessageResponse>> updateDraft(
      @PathVariable UUID messageId, @Valid @RequestBody UpdateChatDraftRequest request) {
    UUID currentUserId = SecurityUtils.getCurrentUserId();
    return success(
        chatService.updateDraft(currentUserId, messageId, request),
        "Cập nhật thẻ nháp giao dịch thành công");
  }

  @PostMapping("/messages/{messageId}/confirm-transaction")
  public ResponseEntity<SingleResponse<ConfirmChatDraftResponse>> confirmTransactionDraft(
      @PathVariable UUID messageId,
      @Valid @RequestBody(required = false) ConfirmChatDraftRequest request) {
    UUID currentUserId = SecurityUtils.getCurrentUserId();
    return success(
        chatService.confirmTransactionDraft(currentUserId, messageId, request),
        "Đã lưu giao dịch từ Miu Miu vào sổ thành công");
  }

  @DeleteMapping("/messages")
  public ResponseEntity<SuccessResponse> clearHistory(
      @RequestParam(required = false) ChatMode mode) {
    UUID currentUserId = SecurityUtils.getCurrentUserId();
    chatService.clearHistory(currentUserId, mode);
    return success("Xóa lịch sử trò chuyện thành công");
  }

  @GetMapping("/suggestions")
  public ResponseEntity<SingleResponse<ChatSuggestionsResponse>> getSuggestions() {
    UUID currentUserId = SecurityUtils.getCurrentUserId();
    return success(chatService.getSuggestions(currentUserId), "Lấy gợi ý trò chuyện thành công");
  }
}
