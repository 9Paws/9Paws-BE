package com.ninepaws.backend.exceptions.error;

import com.ninepaws.backend.exceptions.AppErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum RecurringErrorCode implements AppErrorCode {
  RECURRING_NOT_FOUND("REC_601", "Không tìm thấy giao dịch định kỳ", HttpStatus.NOT_FOUND),
  RECURRING_CATEGORY_TYPE_MISMATCH(
      "REC_602", "Loại danh mục không khớp với loại giao dịch định kỳ", HttpStatus.BAD_REQUEST),
  RECURRING_DATE_RANGE_INVALID(
      "REC_603", "Ngày kết thúc phải lớn hơn hoặc bằng ngày bắt đầu", HttpStatus.BAD_REQUEST),
  RECURRING_DAY_OF_PERIOD_INVALID(
      "REC_604", "Ngày lặp lại không hợp lệ cho chu kỳ đã chọn", HttpStatus.BAD_REQUEST),
  RECURRING_AMOUNT_INVALID(
      "REC_605",
      "Số tiền dự kiến phải nằm trong khoảng từ 0.01 đến 9999999999999999.99",
      HttpStatus.BAD_REQUEST),
  RECURRING_IN_PAST_ENDED(
      "REC_606",
      "Khoảng thời gian áp dụng không còn kỳ hạn hợp lệ nào trước ngày kết thúc",
      HttpStatus.BAD_REQUEST);

  private final String errorCode;
  private final String message;
  private final HttpStatus httpStatus;
}
