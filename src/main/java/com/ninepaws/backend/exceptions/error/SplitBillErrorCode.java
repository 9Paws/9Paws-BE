package com.ninepaws.backend.exceptions.error;

import com.ninepaws.backend.exceptions.AppErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum SplitBillErrorCode implements AppErrorCode {
  SPLIT_BILL_NOT_FOUND("SPLIT_701", "Không tìm thấy hóa đơn chia tiền", HttpStatus.NOT_FOUND),
  SPLIT_PARTICIPANT_NOT_FOUND(
      "SPLIT_702", "Không tìm thấy thành viên trong hóa đơn", HttpStatus.NOT_FOUND),
  SPLIT_PARTICIPANTS_INVALID(
      "SPLIT_703",
      "Hóa đơn phải có tối thiểu 2 thành viên, đúng 1 Chủ xị và ít nhất 1 bạn bè",
      HttpStatus.BAD_REQUEST),
  SPLIT_AMOUNT_MISMATCH(
      "SPLIT_704",
      "Tổng tiền phân bổ hoặc tổng tiền các món không khớp với tổng hóa đơn",
      HttpStatus.BAD_REQUEST),
  SPLIT_ITEMS_REQUIRED(
      "SPLIT_705",
      "Chế độ chia theo món yêu cầu danh sách món ăn và thành viên chia hợp lệ",
      HttpStatus.BAD_REQUEST),
  SPLIT_HOST_PAYMENT_IMMUTABLE(
      "SPLIT_706", "Không thể thay đổi trạng thái thanh toán của Chủ xị", HttpStatus.CONFLICT),
  SPLIT_BILL_HAS_SETTLED_PAYMENTS(
      "SPLIT_707",
      "Không thể xóa hóa đơn đã có thành viên thanh toán; vui lòng hoàn tác các khoản đã thu trước",
      HttpStatus.CONFLICT),
  SPLIT_VIETQR_PROVIDER_REQUIRED(
      "SPLIT_708", "Vui lòng chọn ngân hàng có hỗ trợ mã BIN VietQR", HttpStatus.BAD_REQUEST),
  SPLIT_STATUS_TRANSITION_INVALID(
      "SPLIT_709", "Trạng thái thanh toán mục tiêu không hợp lệ", HttpStatus.BAD_REQUEST),
  SPLIT_AMOUNT_INVALID("SPLIT_710", "Số tiền chia bill không hợp lệ", HttpStatus.BAD_REQUEST),
  SPLIT_PARTICIPANT_ALREADY_PAID(
      "SPLIT_711", "Thành viên này đã được xác nhận thanh toán trước đó", HttpStatus.CONFLICT);

  private final String errorCode;
  private final String message;
  private final HttpStatus httpStatus;
}
