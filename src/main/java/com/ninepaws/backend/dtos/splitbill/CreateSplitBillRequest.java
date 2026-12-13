package com.ninepaws.backend.dtos.splitbill;

import com.ninepaws.backend.enums.SplitMethod;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record CreateSplitBillRequest(
    @NotNull(message = "Ví nhận tiền không được để trống") UUID receivingWalletId,
    @NotBlank(message = "Tên hóa đơn không được để trống")
        @Size(max = 200, message = "Tên hóa đơn không được vượt quá 200 ký tự")
        String title,
    @Size(max = 50, message = "Tag không được vượt quá 50 ký tự") String tag,
    @NotNull(message = "Tổng tiền hóa đơn không được để trống")
        @DecimalMin(value = "0.01", message = "Tổng tiền phải tối thiểu 0.01")
        @Digits(integer = 16, fraction = 2, message = "Tổng tiền không hợp lệ")
        BigDecimal totalAmount,
    @NotNull(message = "Cách chia tiền không được để trống") SplitMethod splitMethod,
    @NotNull(message = "Thời gian diễn ra không được để trống") Instant eventDate,
    @Size(max = 200, message = "Tên địa điểm không được vượt quá 200 ký tự") String locationName,
    String locationAddress,
    Double latitude,
    Double longitude,
    UUID vietqrProviderId,
    @Size(max = 20, message = "Mã BIN VietQR không được vượt quá 20 ký tự") String vietqrBankBin,
    @NotBlank(message = "Số tài khoản VietQR không được để trống")
        @Size(max = 50, message = "Số tài khoản không được vượt quá 50 ký tự")
        String vietqrAccountNo,
    @NotBlank(message = "Tên chủ tài khoản VietQR không được để trống")
        @Size(max = 100, message = "Tên chủ tài khoản không được vượt quá 100 ký tự")
        String vietqrAccountName,
    @Size(max = 100, message = "Nội dung chuyển khoản không được vượt quá 100 ký tự")
        String vietqrTransferMessage,
    Boolean autoBalanceHost,
    Boolean recordHostExpense,
    UUID hostExpenseWalletId,
    UUID hostExpenseCategoryId,
    @NotEmpty(message = "Danh sách thành viên không được để trống")
        List<@Valid CreateSplitParticipantRequest> participants,
    List<@Valid CreateSplitItemRequest> items) {}
