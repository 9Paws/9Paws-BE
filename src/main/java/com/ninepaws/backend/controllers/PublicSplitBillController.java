package com.ninepaws.backend.controllers;

import com.ninepaws.backend.dtos.response.base.SingleResponse;
import com.ninepaws.backend.dtos.splitbill.PublicSplitBillResponse;
import com.ninepaws.backend.services.SplitBillService;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/public/split-bills")
@RequiredArgsConstructor
public class PublicSplitBillController extends AbstractBaseController {

  private final SplitBillService splitBillService;

  @GetMapping("/{shareToken}")
  public ResponseEntity<SingleResponse<PublicSplitBillResponse>> getPublicSplitBill(
      @PathVariable String shareToken) {
    return success(
        splitBillService.getPublicSplitBill(shareToken),
        "Lấy thông tin hóa đơn chia tiền thành công");
  }

  @PostMapping("/{shareToken}/participants/{participantId}/confirm-transfer")
  public ResponseEntity<SingleResponse<PublicSplitBillResponse>> confirmPublicTransfer(
      @PathVariable String shareToken, @PathVariable UUID participantId) {
    return success(
        splitBillService.confirmPublicTransfer(shareToken, participantId),
        "Đã gửi xác nhận chuyển khoản tới chủ hóa đơn");
  }
}
