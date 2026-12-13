package com.ninepaws.backend.services.impl;

import com.ninepaws.backend.entities.Category;
import com.ninepaws.backend.entities.Provider;
import com.ninepaws.backend.entities.Wallet;
import com.ninepaws.backend.enums.TransactionType;
import com.ninepaws.backend.enums.WalletType;
import com.ninepaws.backend.repositories.CategoryRepository;
import com.ninepaws.backend.repositories.WalletRepository;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@RequiredArgsConstructor
public class MiuMiuTransactionTools {

  private final WalletRepository walletRepository;
  private final CategoryRepository categoryRepository;

  public record ActiveWalletOption(
      UUID walletId,
      String name,
      WalletType type,
      String providerCode,
      String providerShortName,
      boolean isDefault,
      BigDecimal balance) {}

  public record AvailableCategoryOption(
      UUID categoryId, String name, TransactionType type, String groupName) {}

  @Tool(
      description =
          "Lấy danh sách ví đang hoạt động (không bị lưu trữ) của người dùng để đối chiếu tên ví, ngân hàng và ví mặc định")
  @Transactional(readOnly = true)
  public List<ActiveWalletOption> getUserActiveWallets(ToolContext toolContext) {
    UUID userId = MiuMiuToolContextSupport.requireUserId(toolContext);
    return walletRepository.findAllActiveByUserIdWithProvider(userId, null).stream()
        .map(this::toActiveWalletOption)
        .toList();
  }

  @Tool(
      description =
          "Lấy danh sách danh mục thu/chi hợp lệ (gồm danh mục mặc định hệ thống và danh mục tự tạo) của người dùng")
  @Transactional(readOnly = true)
  public List<AvailableCategoryOption> getUserCategories(ToolContext toolContext) {
    UUID userId = MiuMiuToolContextSupport.requireUserId(toolContext);
    return categoryRepository.searchAvailableForUser(userId, null, null, null).stream()
        .map(this::toAvailableCategoryOption)
        .toList();
  }

  private ActiveWalletOption toActiveWalletOption(Wallet wallet) {
    Provider provider = wallet.getProvider();
    return new ActiveWalletOption(
        wallet.getId(),
        wallet.getName(),
        wallet.getType(),
        provider != null ? provider.getCode() : null,
        provider != null ? provider.getShortName() : null,
        wallet.isDefault(),
        wallet.getBalance());
  }

  private AvailableCategoryOption toAvailableCategoryOption(Category category) {
    return new AvailableCategoryOption(
        category.getId(), category.getName(), category.getType(), category.getGroupName());
  }
}
