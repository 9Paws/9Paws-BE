package com.ninepaws.backend.exceptions.error;

import com.ninepaws.backend.exceptions.AppErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum TransactionErrorCode implements AppErrorCode {
  TRANSACTION_NOT_FOUND("TX_401", "Không tìm thấy giao dịch", HttpStatus.NOT_FOUND),
  TRANSACTION_AMOUNT_INVALID("TX_402", "Số tiền giao dịch phải lớn hơn 0", HttpStatus.BAD_REQUEST),
  SPLIT_BILL_SETTLEMENT_IMMUTABLE(
      "TX_403",
      "Giao dịch thu nợ chia bill không thể sửa hoặc xóa trực tiếp; vui lòng hoàn tác trong mục Chia bill",
      HttpStatus.CONFLICT),
  INVALID_PERIOD("TX_404", "Tháng hoặc năm truy vấn không hợp lệ", HttpStatus.BAD_REQUEST);

  private final String errorCode;
  private final String message;
  private final HttpStatus httpStatus;
}
