package com.ninepaws.backend.exceptions.error;

import com.ninepaws.backend.exceptions.AppErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum ChatErrorCode implements AppErrorCode {
  CHAT_MESSAGE_NOT_FOUND("CHAT_801", "Không tìm thấy tin nhắn trò chuyện", HttpStatus.NOT_FOUND),
  CHAT_DRAFT_NOT_AVAILABLE(
      "CHAT_802",
      "Tin nhắn này không chứa thẻ nháp giao dịch hợp lệ để thao tác",
      HttpStatus.CONFLICT),
  CHAT_DRAFT_ALREADY_CONFIRMED(
      "CHAT_803",
      "Thẻ nháp giao dịch này đã được xác nhận lưu vào sổ trước đó",
      HttpStatus.CONFLICT),
  CHAT_DRAFT_INVALID("CHAT_804", "Dữ liệu thẻ nháp giao dịch không hợp lệ", HttpStatus.BAD_REQUEST),
  AI_SERVICE_UNAVAILABLE(
      "CHAT_805",
      "Trợ lý Miu Miu hiện đang bận hoặc chưa được cấu hình; vui lòng thử lại sau",
      HttpStatus.SERVICE_UNAVAILABLE),
  CHAT_RATE_LIMIT_EXCEEDED(
      "CHAT_806",
      "Bạn gửi tin nhắn quá nhanh; vui lòng chờ giây lát trước khi tiếp tục trò chuyện với Miu Miu",
      HttpStatus.TOO_MANY_REQUESTS);

  private final String errorCode;
  private final String message;
  private final HttpStatus httpStatus;
}
