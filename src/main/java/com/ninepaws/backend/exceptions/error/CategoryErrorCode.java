package com.ninepaws.backend.exceptions.error;

import com.ninepaws.backend.exceptions.AppErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum CategoryErrorCode implements AppErrorCode {
  CATEGORY_NOT_FOUND("CAT_301", "Không tìm thấy danh mục", HttpStatus.NOT_FOUND),
  SYSTEM_CATEGORY_READ_ONLY(
      "CAT_302",
      "Không thể chỉnh sửa hoặc xóa danh mục mặc định của hệ thống",
      HttpStatus.FORBIDDEN),
  CATEGORY_DUPLICATE(
      "CAT_303", "Tên danh mục đã tồn tại trong cùng phân loại", HttpStatus.CONFLICT),
  CATEGORY_IN_USE(
      "CAT_304",
      "Không thể xóa danh mục đang được sử dụng trong giao dịch hoặc giao dịch định kỳ",
      HttpStatus.CONFLICT),
  CATEGORY_TYPE_MISMATCH(
      "CAT_305", "Loại danh mục không khớp với loại giao dịch", HttpStatus.BAD_REQUEST);

  private final String errorCode;
  private final String message;
  private final HttpStatus httpStatus;
}
