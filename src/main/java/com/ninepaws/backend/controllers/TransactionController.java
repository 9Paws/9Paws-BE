package com.ninepaws.backend.controllers;

import com.ninepaws.backend.dtos.response.base.SingleResponse;
import com.ninepaws.backend.dtos.response.base.SuccessResponse;
import com.ninepaws.backend.dtos.transaction.CreateTransactionRequest;
import com.ninepaws.backend.dtos.transaction.MonthlyTransactionHistoryResponse;
import com.ninepaws.backend.dtos.transaction.QuickChangeCategoryRequest;
import com.ninepaws.backend.dtos.transaction.TransactionResponse;
import com.ninepaws.backend.dtos.transaction.UpdateTransactionRequest;
import com.ninepaws.backend.enums.TransactionType;
import com.ninepaws.backend.security.SecurityUtils;
import com.ninepaws.backend.services.TransactionService;
import jakarta.validation.Valid;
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
@RequestMapping("/api/v1/transactions")
@RequiredArgsConstructor
public class TransactionController extends AbstractBaseController {

  private final TransactionService transactionService;

  @GetMapping
  public ResponseEntity<SingleResponse<MonthlyTransactionHistoryResponse>> getMonthlyHistory(
      @RequestParam(required = false) Integer month,
      @RequestParam(required = false) Integer year,
      @RequestParam(required = false) TransactionType type,
      @RequestParam(required = false) UUID categoryId,
      @RequestParam(required = false) UUID walletId,
      @RequestParam(required = false) String keyword) {
    UUID currentUserId = SecurityUtils.getCurrentUserId();
    return success(
        transactionService.getMonthlyHistory(
            currentUserId, month, year, type, categoryId, walletId, keyword),
        "Lấy lịch sử giao dịch thành công");
  }

  @GetMapping("/{id}")
  public ResponseEntity<SingleResponse<TransactionResponse>> getTransactionById(
      @PathVariable UUID id) {
    UUID currentUserId = SecurityUtils.getCurrentUserId();
    return success(
        transactionService.getTransactionById(currentUserId, id),
        "Lấy chi tiết giao dịch thành công");
  }

  @PostMapping
  public ResponseEntity<SingleResponse<TransactionResponse>> createTransaction(
      @Valid @RequestBody CreateTransactionRequest request) {
    UUID currentUserId = SecurityUtils.getCurrentUserId();
    return created(
        transactionService.createManualTransaction(currentUserId, request),
        "Ghi nhận giao dịch mới thành công");
  }

  @PutMapping("/{id}")
  public ResponseEntity<SingleResponse<TransactionResponse>> updateTransaction(
      @PathVariable UUID id, @Valid @RequestBody UpdateTransactionRequest request) {
    UUID currentUserId = SecurityUtils.getCurrentUserId();
    return success(
        transactionService.updateTransaction(currentUserId, id, request),
        "Cập nhật giao dịch thành công");
  }

  @PatchMapping("/{id}/category")
  public ResponseEntity<SingleResponse<TransactionResponse>> quickChangeCategory(
      @PathVariable UUID id, @Valid @RequestBody QuickChangeCategoryRequest request) {
    UUID currentUserId = SecurityUtils.getCurrentUserId();
    return success(
        transactionService.quickChangeCategory(currentUserId, id, request),
        "Đổi danh mục giao dịch thành công");
  }

  @DeleteMapping("/{id}")
  public ResponseEntity<SuccessResponse> deleteTransaction(@PathVariable UUID id) {
    UUID currentUserId = SecurityUtils.getCurrentUserId();
    transactionService.deleteTransaction(currentUserId, id);
    return success("Xóa giao dịch thành công");
  }
}
