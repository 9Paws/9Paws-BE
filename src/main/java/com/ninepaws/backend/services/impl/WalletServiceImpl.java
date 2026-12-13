package com.ninepaws.backend.services.impl;

import com.ninepaws.backend.dtos.wallet.CreateWalletRequest;
import com.ninepaws.backend.dtos.wallet.UpdateWalletRequest;
import com.ninepaws.backend.dtos.wallet.WalletListResponse;
import com.ninepaws.backend.dtos.wallet.WalletResponse;
import com.ninepaws.backend.entities.Provider;
import com.ninepaws.backend.entities.User;
import com.ninepaws.backend.entities.Wallet;
import com.ninepaws.backend.enums.ProviderType;
import com.ninepaws.backend.enums.SplitBillStatus;
import com.ninepaws.backend.enums.WalletType;
import com.ninepaws.backend.exceptions.BaseAppException;
import com.ninepaws.backend.exceptions.error.UserErrorCode;
import com.ninepaws.backend.exceptions.error.WalletErrorCode;
import com.ninepaws.backend.repositories.ProviderRepository;
import com.ninepaws.backend.repositories.RecurringTransactionRepository;
import com.ninepaws.backend.repositories.SplitBillRepository;
import com.ninepaws.backend.repositories.UserRepository;
import com.ninepaws.backend.repositories.WalletRepository;
import com.ninepaws.backend.services.WalletService;
import com.ninepaws.backend.utils.MoneyUtils;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class WalletServiceImpl implements WalletService {

  private static final BigDecimal MIN_TARGET_AMOUNT = new BigDecimal("0.01");
  private static final BigDecimal MAX_MONEY_AMOUNT = new BigDecimal("9999999999999999.99");

  private final WalletRepository walletRepository;
  private final ProviderRepository providerRepository;
  private final UserRepository userRepository;
  private final SplitBillRepository splitBillRepository;
  private final RecurringTransactionRepository recurringTransactionRepository;

  @Override
  @Transactional(readOnly = true)
  public WalletListResponse getWallets(UUID userId, WalletType type) {
    List<Wallet> wallets = walletRepository.findAllActiveByUserIdWithProvider(userId, type);
    List<WalletResponse> responses = wallets.stream().map(WalletResponse::from).toList();
    BigDecimal totalBalance =
        wallets.stream()
            .map(w -> w.getBalance() != null ? MoneyUtils.scale(w.getBalance()) : MoneyUtils.ZERO)
            .reduce(MoneyUtils.ZERO, BigDecimal::add);
    return new WalletListResponse(totalBalance, responses.size(), responses);
  }

  @Override
  @Transactional(readOnly = true)
  public WalletResponse getWalletById(UUID userId, UUID walletId) {
    Wallet wallet =
        walletRepository
            .findByIdAndUserIdWithProvider(walletId, userId)
            .filter(w -> !w.isArchived())
            .orElseThrow(() -> new BaseAppException(WalletErrorCode.WALLET_NOT_FOUND));
    return WalletResponse.from(wallet);
  }

  @Override
  @Transactional
  public WalletResponse createWallet(UUID userId, CreateWalletRequest request) {
    User user = lockUserOrThrow(userId);

    WalletType type = request.type();
    Provider provider = resolveAndValidateProvider(type, request.providerId());

    BigDecimal targetAmount = null;
    LocalDate targetDate = null;
    boolean isDefault;

    if (type == WalletType.PIGGY_BANK) {
      if (Boolean.TRUE.equals(request.isDefault())) {
        throw new BaseAppException(WalletErrorCode.PIGGY_BANK_CANNOT_BE_DEFAULT);
      }
      validateTargetAmount(request.targetAmount());
      targetAmount = MoneyUtils.scale(request.targetAmount());
      targetDate = request.targetDate();
      isDefault = false;
    } else {
      boolean requestedDefault = Boolean.TRUE.equals(request.isDefault());
      if (requestedDefault) {
        walletRepository.clearDefaultByUserId(userId);
        // Re-fetch user and provider after @Modifying(clearAutomatically = true)
        user = lockUserOrThrow(userId);
        if (provider != null) {
          UUID providerId = provider.getId();
          provider =
              providerRepository
                  .findById(providerId)
                  .orElseThrow(() -> new BaseAppException(WalletErrorCode.PROVIDER_NOT_FOUND));
        }
        isDefault = true;
      } else {
        boolean hasExistingDefault =
            walletRepository.existsByUserIdAndIsArchivedFalseAndIsDefaultTrue(userId);
        isDefault = !hasExistingDefault;
      }
    }

    BigDecimal rawBalance = request.balance() != null ? request.balance() : MoneyUtils.ZERO;
    if (rawBalance.compareTo(BigDecimal.ZERO) < 0
        || rawBalance.compareTo(MAX_MONEY_AMOUNT) > 0
        || rawBalance.stripTrailingZeros().scale() > 2) {
      throw new BaseAppException(WalletErrorCode.PIGGY_BANK_TARGET_REQUIRED);
    }
    BigDecimal initialBalance = MoneyUtils.scale(rawBalance);

    Wallet wallet =
        Wallet.builder()
            .user(user)
            .provider(provider)
            .name(request.name().trim())
            .type(type)
            .balance(initialBalance)
            .isDefault(isDefault)
            .targetAmount(targetAmount)
            .targetDate(targetDate)
            .iconUrl(normalizeOptional(request.iconUrl()))
            .isArchived(false)
            .build();

    Wallet saved = walletRepository.saveAndFlush(wallet);
    log.info("Created wallet id={} type={} for user={}", saved.getId(), type, userId);
    return WalletResponse.from(saved);
  }

  @Override
  @Transactional
  public WalletResponse updateWallet(UUID userId, UUID walletId, UpdateWalletRequest request) {
    lockUserOrThrow(userId);
    Wallet wallet = lockActiveWalletOrThrow(walletId, userId);

    if (wallet.getType() == WalletType.PIGGY_BANK) {
      if (Boolean.TRUE.equals(request.isDefault())) {
        throw new BaseAppException(WalletErrorCode.PIGGY_BANK_CANNOT_BE_DEFAULT);
      }
      if (request.targetAmount() != null) {
        validateTargetAmount(request.targetAmount());
        wallet.setTargetAmount(MoneyUtils.scale(request.targetAmount()));
      }
      wallet.setTargetDate(request.targetDate());
    } else if (request.isDefault() != null) {
      if (request.isDefault()) {
        walletRepository.clearDefaultByUserId(userId);
        wallet = lockActiveWalletOrThrow(walletId, userId);
        wallet.setDefault(true);
      } else {
        wallet.setDefault(false);
      }
    }

    wallet.setName(request.name().trim());
    wallet.setIconUrl(normalizeOptional(request.iconUrl()));

    Wallet saved = walletRepository.saveAndFlush(wallet);
    return WalletResponse.from(saved);
  }

  @Override
  @Transactional
  public WalletResponse setDefaultWallet(UUID userId, UUID walletId) {
    lockUserOrThrow(userId);
    Wallet wallet = lockActiveWalletOrThrow(walletId, userId);
    if (wallet.getType() == WalletType.PIGGY_BANK) {
      throw new BaseAppException(WalletErrorCode.PIGGY_BANK_CANNOT_BE_DEFAULT);
    }

    walletRepository.clearDefaultByUserId(userId);
    wallet = lockActiveWalletOrThrow(walletId, userId);
    wallet.setDefault(true);

    Wallet saved = walletRepository.saveAndFlush(wallet);
    return WalletResponse.from(saved);
  }

  @Override
  @Transactional
  public void archiveWallet(UUID userId, UUID walletId) {
    lockUserOrThrow(userId);
    Wallet wallet = lockActiveWalletOrThrow(walletId, userId);

    if (splitBillRepository.existsByReceivingWalletIdAndStatus(
        walletId, SplitBillStatus.COLLECTING)) {
      throw new BaseAppException(WalletErrorCode.WALLET_HAS_ACTIVE_SPLIT_BILL);
    }

    boolean wasDefault = wallet.isDefault();
    recurringTransactionRepository.deactivateAllByWalletId(walletId);

    // Re-acquire after @Modifying(clearAutomatically = true)
    wallet = lockActiveWalletOrThrow(walletId, userId);
    wallet.setArchived(true);
    wallet.setDefault(false);
    walletRepository.save(wallet);

    if (wasDefault) {
      walletRepository
          .findFirstByUserIdAndIsArchivedFalseAndTypeNotOrderByUpdatedAtDesc(
              userId, WalletType.PIGGY_BANK)
          .ifPresent(
              nextDefault -> {
                nextDefault.setDefault(true);
                walletRepository.save(nextDefault);
              });
    }
    log.info("Archived wallet id={} for user={}", walletId, userId);
  }

  private User lockUserOrThrow(UUID userId) {
    return userRepository
        .findByIdForUpdate(userId)
        .orElseThrow(() -> new BaseAppException(UserErrorCode.USER_NOT_FOUND));
  }

  private void validateTargetAmount(BigDecimal targetAmount) {
    if (targetAmount == null
        || targetAmount.compareTo(MIN_TARGET_AMOUNT) < 0
        || targetAmount.compareTo(MAX_MONEY_AMOUNT) > 0
        || targetAmount.stripTrailingZeros().scale() > 2) {
      throw new BaseAppException(WalletErrorCode.PIGGY_BANK_TARGET_REQUIRED);
    }
  }

  private Wallet lockActiveWalletOrThrow(UUID walletId, UUID userId) {
    Wallet wallet =
        walletRepository
            .findByIdAndUserIdForUpdateAnyArchiveState(walletId, userId)
            .orElseThrow(() -> new BaseAppException(WalletErrorCode.WALLET_NOT_FOUND));
    if (wallet.isArchived()) {
      throw new BaseAppException(WalletErrorCode.WALLET_ARCHIVED);
    }
    return wallet;
  }

  private String normalizeOptional(String value) {
    if (value == null || value.isBlank()) {
      return null;
    }
    return value.trim();
  }

  private Provider resolveAndValidateProvider(WalletType walletType, UUID providerId) {
    if (walletType == WalletType.CASH || walletType == WalletType.PIGGY_BANK) {
      if (providerId != null) {
        throw new BaseAppException(WalletErrorCode.PROVIDER_NOT_ALLOWED_FOR_WALLET_TYPE);
      }
      return null;
    }

    if (providerId == null) {
      throw new BaseAppException(WalletErrorCode.PROVIDER_TYPE_MISMATCH);
    }
    Provider provider =
        providerRepository
            .findById(providerId)
            .orElseThrow(() -> new BaseAppException(WalletErrorCode.PROVIDER_NOT_FOUND));

    ProviderType expectedProviderType =
        walletType == WalletType.BANK ? ProviderType.BANK : ProviderType.E_WALLET;
    if (provider.getType() != expectedProviderType) {
      throw new BaseAppException(WalletErrorCode.PROVIDER_TYPE_MISMATCH);
    }
    return provider;
  }
}
