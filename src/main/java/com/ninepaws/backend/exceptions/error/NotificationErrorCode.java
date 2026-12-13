package com.ninepaws.backend.exceptions.error;

import com.ninepaws.backend.exceptions.AppErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum NotificationErrorCode implements AppErrorCode {
  NOTIFICATION_NOT_FOUND("NOTI_651", "Không tìm thấy thông báo", HttpStatus.NOT_FOUND),
  NOTIFICATION_NOT_ACTIONABLE(
      "NOTI_652", "Thông báo này không hỗ trợ thao tác xác nhận hoặc bỏ qua", HttpStatus.CONFLICT),
  NOTIFICATION_ALREADY_PROCESSED(
      "NOTI_653", "Thông báo định kỳ này đã được xử lý trước đó", HttpStatus.CONFLICT),
  RECURRING_TEMPLATE_DELETED(
      "NOTI_654",
      "Mẫu giao dịch định kỳ đã bị xóa; bạn chỉ có thể bỏ qua thông báo này",
      HttpStatus.CONFLICT),
  RECURRING_WALLET_ARCHIVED(
      "NOTI_655",
      "Ví liên kết với mẫu định kỳ đã bị lưu trữ; bạn chỉ có thể bỏ qua thông báo này",
      HttpStatus.CONFLICT);

  private final String errorCode;
  private final String message;
  private final HttpStatus httpStatus;
}
