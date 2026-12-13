package com.ninepaws.backend.controllers;

import com.ninepaws.backend.dtos.recurring.CreateRecurringTransactionRequest;
import com.ninepaws.backend.dtos.recurring.RecurringTransactionResponse;
import com.ninepaws.backend.dtos.recurring.ToggleRecurringStatusRequest;
import com.ninepaws.backend.dtos.recurring.UpdateRecurringTransactionRequest;
import com.ninepaws.backend.dtos.response.base.SingleResponse;
import com.ninepaws.backend.dtos.response.base.SuccessResponse;
import com.ninepaws.backend.security.SecurityUtils;
import com.ninepaws.backend.services.RecurringTransactionService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/recurring-transactions")
@RequiredArgsConstructor
public class RecurringTransactionController extends AbstractBaseController {

  private final RecurringTransactionService recurringTransactionService;

  @GetMapping
  public ResponseEntity<SingleResponse<List<RecurringTransactionResponse>>>
      getRecurringTransactions(@RequestParam(required = false) Boolean isActive) {
    UUID currentUserId = SecurityUtils.getCurrentUserId();
    return success(
        recurringTransactionService.getRecurringTransactions(currentUserId, isActive),
        "Lấy danh sách giao dịch định kỳ thành công");
  }

  @GetMapping("/{id}")
  public ResponseEntity<SingleResponse<RecurringTransactionResponse>> getRecurringTransactionById(
      @PathVariable UUID id) {
    UUID currentUserId = SecurityUtils.getCurrentUserId();
    return success(
        recurringTransactionService.getRecurringTransactionById(currentUserId, id),
        "Lấy chi tiết giao dịch định kỳ thành công");
  }

  @PostMapping
  public ResponseEntity<SingleResponse<RecurringTransactionResponse>> createRecurringTransaction(
      @Valid @RequestBody CreateRecurringTransactionRequest request) {
    UUID currentUserId = SecurityUtils.getCurrentUserId();
    return created(
        recurringTransactionService.createRecurringTransaction(currentUserId, request),
        "Tạo giao dịch định kỳ thành công");
  }

  @PutMapping("/{id}")
  public ResponseEntity<SingleResponse<RecurringTransactionResponse>> updateRecurringTransaction(
      @PathVariable UUID id, @Valid @RequestBody UpdateRecurringTransactionRequest request) {
    UUID currentUserId = SecurityUtils.getCurrentUserId();
    return success(
        recurringTransactionService.updateRecurringTransaction(currentUserId, id, request),
        "Cập nhật giao dịch định kỳ thành công");
  }

  @PatchMapping("/{id}/toggle")
  public ResponseEntity<SingleResponse<RecurringTransactionResponse>> toggleRecurringTransaction(
      @PathVariable UUID id, @RequestBody(required = false) ToggleRecurringStatusRequest request) {
    UUID currentUserId = SecurityUtils.getCurrentUserId();
    Boolean targetActive = request != null ? request.isActive() : null;
    return success(
        recurringTransactionService.toggleRecurringTransaction(currentUserId, id, targetActive),
        "Cập nhật trạng thái giao dịch định kỳ thành công");
  }

  @DeleteMapping("/{id}")
  public ResponseEntity<SuccessResponse> deleteRecurringTransaction(@PathVariable UUID id) {
    UUID currentUserId = SecurityUtils.getCurrentUserId();
    recurringTransactionService.deleteRecurringTransaction(currentUserId, id);
    return success("Xóa giao dịch định kỳ thành công");
  }
}
