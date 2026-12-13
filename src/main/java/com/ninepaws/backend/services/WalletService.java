package com.ninepaws.backend.services;

import com.ninepaws.backend.dtos.wallet.CreateWalletRequest;
import com.ninepaws.backend.dtos.wallet.UpdateWalletRequest;
import com.ninepaws.backend.dtos.wallet.WalletListResponse;
import com.ninepaws.backend.dtos.wallet.WalletResponse;
import com.ninepaws.backend.enums.WalletType;
import java.util.UUID;

public interface WalletService {
  WalletListResponse getWallets(UUID userId, WalletType type);

  WalletResponse getWalletById(UUID userId, UUID walletId);

  WalletResponse createWallet(UUID userId, CreateWalletRequest request);

  WalletResponse updateWallet(UUID userId, UUID walletId, UpdateWalletRequest request);

  WalletResponse setDefaultWallet(UUID userId, UUID walletId);

  void archiveWallet(UUID userId, UUID walletId);
}
