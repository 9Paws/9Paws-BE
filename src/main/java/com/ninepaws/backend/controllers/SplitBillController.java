package com.ninepaws.backend.controllers;

import com.ninepaws.backend.dtos.response.base.PageResponse;
import com.ninepaws.backend.dtos.response.base.SingleResponse;
import com.ninepaws.backend.dtos.response.base.SuccessResponse;
import com.ninepaws.backend.dtos.splitbill.CreateSplitBillRequest;
import com.ninepaws.backend.dtos.splitbill.SplitBillDetailResponse;
import com.ninepaws.backend.dtos.splitbill.SplitBillSummaryResponse;
import com.ninepaws.backend.dtos.splitbill.UpdateParticipantPaymentStatusRequest;
import com.ninepaws.backend.enums.SplitBillParticipantFilter;
import com.ninepaws.backend.enums.SplitBillStatus;
import com.ninepaws.backend.security.SecurityUtils;
import com.ninepaws.backend.services.SplitBillService;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/split-bills")
@RequiredArgsConstructor
public class SplitBillController extends AbstractBaseController {

  private final SplitBillService splitBillService;

  @GetMapping
  public ResponseEntity<SingleResponse<PageResponse<SplitBillSummaryResponse>>> getSplitBills(
      @RequestParam(required = false) SplitBillStatus status,
      @RequestParam(required = false) String keyword,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size) {
    UUID currentUserId = SecurityUtils.getCurrentUserId();
    return successPage(
        splitBillService.getSplitBills(currentUserId, status, keyword, page, size),
        "Lấy danh sách hóa đơn chia tiền thành công");
  }

  @GetMapping("/{id}")
  public ResponseEntity<SingleResponse<SplitBillDetailResponse>> getSplitBillDetail(
      @PathVariable UUID id,
      @RequestParam(defaultValue = "ALL") SplitBillParticipantFilter participantFilter) {
    UUID currentUserId = SecurityUtils.getCurrentUserId();
    return success(
        splitBillService.getSplitBillDetail(currentUserId, id, participantFilter),
        "Lấy chi tiết hóa đơn chia tiền thành công");
  }

  @PostMapping
  public ResponseEntity<SingleResponse<SplitBillDetailResponse>> createSplitBill(
      @Valid @RequestBody CreateSplitBillRequest request) {
    UUID currentUserId = SecurityUtils.getCurrentUserId();
    return created(
        splitBillService.createSplitBill(currentUserId, request),
        "Tạo hóa đơn chia tiền thành công");
  }

  @PatchMapping("/{id}/participants/{participantId}/status")
  public ResponseEntity<SingleResponse<SplitBillDetailResponse>> updateParticipantPaymentStatus(
      @PathVariable UUID id,
      @PathVariable UUID participantId,
      @Valid @RequestBody UpdateParticipantPaymentStatusRequest request) {
    UUID currentUserId = SecurityUtils.getCurrentUserId();
    return success(
        splitBillService.updateParticipantPaymentStatus(
            currentUserId, id, participantId, request.paymentStatus()),
        "Cập nhật trạng thái thanh toán thành viên thành công");
  }

  @DeleteMapping("/{id}")
  public ResponseEntity<SuccessResponse> deleteSplitBill(@PathVariable UUID id) {
    UUID currentUserId = SecurityUtils.getCurrentUserId();
    splitBillService.deleteSplitBill(currentUserId, id);
    return success("Xóa hóa đơn chia tiền thành công");
  }
}
