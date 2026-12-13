package com.ninepaws.backend.controllers;

import com.ninepaws.backend.dtos.response.base.SingleResponse;
import com.ninepaws.backend.dtos.response.base.SuccessResponse;
import com.ninepaws.backend.dtos.wallet.CreateWalletRequest;
import com.ninepaws.backend.dtos.wallet.UpdateWalletRequest;
import com.ninepaws.backend.dtos.wallet.WalletListResponse;
import com.ninepaws.backend.dtos.wallet.WalletResponse;
import com.ninepaws.backend.enums.WalletType;
import com.ninepaws.backend.security.SecurityUtils;
import com.ninepaws.backend.services.WalletService;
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
@RequestMapping("/api/v1/wallets")
@RequiredArgsConstructor
public class WalletController extends AbstractBaseController {

  private final WalletService walletService;

  @GetMapping
  public ResponseEntity<SingleResponse<WalletListResponse>> getWallets(
      @RequestParam(required = false) WalletType type) {
    UUID currentUserId = SecurityUtils.getCurrentUserId();
    return success(walletService.getWallets(currentUserId, type), "Lấy danh sách ví thành công");
  }

  @GetMapping("/{id}")
  public ResponseEntity<SingleResponse<WalletResponse>> getWalletById(@PathVariable UUID id) {
    UUID currentUserId = SecurityUtils.getCurrentUserId();
    return success(
        walletService.getWalletById(currentUserId, id), "Lấy thông tin chi tiết ví thành công");
  }

  @PostMapping
  public ResponseEntity<SingleResponse<WalletResponse>> createWallet(
      @Valid @RequestBody CreateWalletRequest request) {
    UUID currentUserId = SecurityUtils.getCurrentUserId();
    return created(walletService.createWallet(currentUserId, request), "Tạo ví mới thành công");
  }

  @PutMapping("/{id}")
  public ResponseEntity<SingleResponse<WalletResponse>> updateWallet(
      @PathVariable UUID id, @Valid @RequestBody UpdateWalletRequest request) {
    UUID currentUserId = SecurityUtils.getCurrentUserId();
    return success(
        walletService.updateWallet(currentUserId, id, request), "Cập nhật thông tin ví thành công");
  }

  @PatchMapping("/{id}/default")
  public ResponseEntity<SingleResponse<WalletResponse>> setDefaultWallet(@PathVariable UUID id) {
    UUID currentUserId = SecurityUtils.getCurrentUserId();
    return success(walletService.setDefaultWallet(currentUserId, id), "Đặt ví mặc định thành công");
  }

  @DeleteMapping("/{id}")
  public ResponseEntity<SuccessResponse> archiveWallet(@PathVariable UUID id) {
    UUID currentUserId = SecurityUtils.getCurrentUserId();
    walletService.archiveWallet(currentUserId, id);
    return success("Lưu trữ ví thành công");
  }
}
