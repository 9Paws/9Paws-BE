package com.ninepaws.backend.exceptions.error;

import com.ninepaws.backend.exceptions.AppErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum BudgetErrorCode implements AppErrorCode {
  BUDGET_NOT_FOUND("BUDGET_501", "Không tìm thấy ngân sách", HttpStatus.NOT_FOUND),
  BUDGET_ALREADY_EXISTS(
      "BUDGET_502", "Ngân sách cho hạng mục và tháng này đã tồn tại", HttpStatus.CONFLICT),
  BUDGET_CATEGORY_MUST_BE_EXPENSE(
      "BUDGET_503", "Chỉ có thể thiết lập ngân sách cho danh mục chi tiêu", HttpStatus.BAD_REQUEST),
  BUDGET_LIMIT_INVALID(
      "BUDGET_504",
      "Hạn mức ngân sách phải lớn hơn 0 và tối đa 2 chữ số thập phân",
      HttpStatus.BAD_REQUEST),
  BUDGET_THRESHOLD_INVALID(
      "BUDGET_505", "Ngưỡng cảnh báo phải nằm trong khoảng từ 1 đến 100%", HttpStatus.BAD_REQUEST),
  BUDGET_INVALID_PERIOD(
      "BUDGET_506", "Tháng hoặc năm ngân sách không hợp lệ", HttpStatus.BAD_REQUEST);

  private final String errorCode;
  private final String message;
  private final HttpStatus httpStatus;
}
