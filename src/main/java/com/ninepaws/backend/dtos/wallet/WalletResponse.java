package com.ninepaws.backend.dtos.wallet;

import com.ninepaws.backend.dtos.provider.ProviderResponse;
import com.ninepaws.backend.entities.Wallet;
import com.ninepaws.backend.enums.WalletType;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record WalletResponse(
    UUID id,
    String name,
    WalletType type,
    BigDecimal balance,
    boolean isDefault,
    BigDecimal targetAmount,
    LocalDate targetDate,
    BigDecimal progressPercent,
    String iconUrl,
    boolean isArchived,
    ProviderResponse provider,
    Instant createdAt,
    Instant updatedAt) {

  private static final BigDecimal HUNDRED = new BigDecimal("100.00");
  private static final BigDecimal ZERO_PERCENT = new BigDecimal("0.00");

  public static WalletResponse from(Wallet wallet) {
    return new WalletResponse(
        wallet.getId(),
        wallet.getName(),
        wallet.getType(),
        wallet.getBalance(),
        wallet.isDefault(),
        wallet.getTargetAmount(),
        wallet.getTargetDate(),
        calculateProgress(wallet),
        wallet.getIconUrl(),
        wallet.isArchived(),
        ProviderResponse.from(wallet.getProvider()),
        wallet.getCreatedAt(),
        wallet.getUpdatedAt());
  }

  private static BigDecimal calculateProgress(Wallet wallet) {
    if (wallet.getType() != WalletType.PIGGY_BANK
        || wallet.getTargetAmount() == null
        || wallet.getTargetAmount().compareTo(BigDecimal.ZERO) <= 0) {
      return null;
    }
    BigDecimal balance = wallet.getBalance() != null ? wallet.getBalance() : BigDecimal.ZERO;
    if (balance.compareTo(BigDecimal.ZERO) <= 0) {
      return ZERO_PERCENT;
    }
    BigDecimal percent =
        balance
            .multiply(BigDecimal.valueOf(100))
            .divide(wallet.getTargetAmount(), 2, RoundingMode.HALF_UP);
    if (percent.compareTo(HUNDRED) > 0) {
      return HUNDRED;
    }
    return percent;
  }
}
