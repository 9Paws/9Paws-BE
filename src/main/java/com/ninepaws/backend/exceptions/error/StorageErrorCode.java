package com.ninepaws.backend.exceptions.error;

import com.ninepaws.backend.exceptions.AppErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum StorageErrorCode implements AppErrorCode {
  FILE_EMPTY("FILE_901", "Vui lòng chọn tệp ảnh hợp lệ để tải lên", HttpStatus.BAD_REQUEST),
  FILE_TYPE_NOT_ALLOWED(
      "FILE_902", "Chỉ hỗ trợ định dạng ảnh JPEG, PNG hoặc WebP", HttpStatus.BAD_REQUEST),
  FILE_TOO_LARGE("FILE_903", "Kích thước ảnh đại diện tối đa là 5MB", HttpStatus.BAD_REQUEST),
  FILE_STORAGE_UNAVAILABLE(
      "FILE_904",
      "Hệ thống lưu trữ ảnh hiện không khả dụng; vui lòng thử lại sau",
      HttpStatus.SERVICE_UNAVAILABLE);

  private final String errorCode;
  private final String message;
  private final HttpStatus httpStatus;
}
