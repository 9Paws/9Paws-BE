package com.ninepaws.backend.exceptions.error;

import com.ninepaws.backend.exceptions.AppErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum WalletErrorCode implements AppErrorCode {
  PROVIDER_NOT_FOUND(
      "WALLET_201", "Không tìm thấy ngân hàng hoặc đơn vị ví điện tử", HttpStatus.NOT_FOUND),
  PROVIDER_TYPE_MISMATCH(
      "WALLET_202", "Đơn vị phát hành không khớp với loại ví đã chọn", HttpStatus.BAD_REQUEST),
  WALLET_NOT_FOUND("WALLET_203", "Không tìm thấy ví thanh toán", HttpStatus.NOT_FOUND),
  WALLET_ARCHIVED(
      "WALLET_204", "Ví đã bị lưu trữ và không thể thực hiện thao tác này", HttpStatus.CONFLICT),
  PIGGY_BANK_CANNOT_BE_DEFAULT(
      "WALLET_205", "Heo đất tích lũy không thể đặt làm ví mặc định", HttpStatus.BAD_REQUEST),
  PIGGY_BANK_TARGET_REQUIRED(
      "WALLET_206", "Heo đất tích lũy phải có mục tiêu số tiền lớn hơn 0", HttpStatus.BAD_REQUEST),
  PROVIDER_NOT_ALLOWED_FOR_WALLET_TYPE(
      "WALLET_207",
      "Ví tiền mặt hoặc Heo đất không được gắn đơn vị phát hành",
      HttpStatus.BAD_REQUEST),
  WALLET_HAS_ACTIVE_SPLIT_BILL(
      "WALLET_208",
      "Không thể lưu trữ ví đang được dùng để thu tiền chia bill chưa hoàn tất",
      HttpStatus.CONFLICT);

  private final String errorCode;
  private final String message;
  private final HttpStatus httpStatus;
}
