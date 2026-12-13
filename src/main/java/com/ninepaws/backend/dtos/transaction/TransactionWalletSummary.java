package com.ninepaws.backend.dtos.transaction;

import com.ninepaws.backend.entities.Provider;
import com.ninepaws.backend.entities.Wallet;
import com.ninepaws.backend.enums.WalletType;
import java.util.UUID;

public record TransactionWalletSummary(
    UUID id,
    String name,
    WalletType type,
    boolean isArchived,
    String providerShortName,
    String providerLogoUrl) {

  public static TransactionWalletSummary from(Wallet wallet) {
    if (wallet == null) {
      return null;
    }
    Provider provider = wallet.getProvider();
    return new TransactionWalletSummary(
        wallet.getId(),
        wallet.getName(),
        wallet.getType(),
        wallet.isArchived(),
        provider != null ? provider.getShortName() : null,
        provider != null ? provider.getLogoUrl() : null);
  }
}
