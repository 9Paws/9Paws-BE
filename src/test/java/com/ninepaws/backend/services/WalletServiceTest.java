package com.ninepaws.backend.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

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
import com.ninepaws.backend.exceptions.error.WalletErrorCode;
import com.ninepaws.backend.repositories.ProviderRepository;
import com.ninepaws.backend.repositories.RecurringTransactionRepository;
import com.ninepaws.backend.repositories.SplitBillRepository;
import com.ninepaws.backend.repositories.UserRepository;
import com.ninepaws.backend.repositories.WalletRepository;
import com.ninepaws.backend.services.impl.WalletServiceImpl;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class WalletServiceTest {

  @Mock private WalletRepository walletRepository;
  @Mock private ProviderRepository providerRepository;
  @Mock private UserRepository userRepository;
  @Mock private SplitBillRepository splitBillRepository;
  @Mock private RecurringTransactionRepository recurringTransactionRepository;

  @InjectMocks private WalletServiceImpl walletService;

  private final UUID userId = UUID.randomUUID();
  private final User user =
      User.builder().id(userId).fullName("Mai Nguyễn").email("mai@test.com").build();

  @Test
  @DisplayName("createWallet creates BANK wallet and auto-defaults when user has no default wallet")
  void shouldCreateBankWalletAndAutoSetDefault() {
    UUID providerId = UUID.randomUUID();
    Provider vcb =
        Provider.builder()
            .id(providerId)
            .code("VCB")
            .binCode("970436")
            .shortName("Vietcombank")
            .fullName("Ngân hàng TMCP Ngoại thương Việt Nam")
            .type(ProviderType.BANK)
            .build();
    CreateWalletRequest request =
        new CreateWalletRequest(
            "Tài khoản chính",
            WalletType.BANK,
            providerId,
            new BigDecimal("10250000.00"),
            false,
            null,
            null,
            null);

    when(userRepository.findByIdForUpdate(userId)).thenReturn(Optional.of(user));
    when(providerRepository.findById(providerId)).thenReturn(Optional.of(vcb));
    when(walletRepository.existsByUserIdAndIsArchivedFalseAndIsDefaultTrue(userId))
        .thenReturn(false);
    when(walletRepository.saveAndFlush(any(Wallet.class)))
        .thenAnswer(
            inv -> {
              Wallet w = inv.getArgument(0);
              w.setId(UUID.randomUUID());
              return w;
            });

    WalletResponse response = walletService.createWallet(userId, request);

    assertThat(response.isDefault()).isTrue();
    assertThat(response.type()).isEqualTo(WalletType.BANK);
    assertThat(response.provider().code()).isEqualTo("VCB");
    assertThat(response.progressPercent()).isNull();
  }

  @Test
  @DisplayName("createWallet rejects BANK wallet with E_WALLET provider")
  void shouldRejectBankWalletWithEWalletProvider() {
    UUID momoId = UUID.randomUUID();
    Provider momo =
        Provider.builder()
            .id(momoId)
            .code("MOMO")
            .shortName("MoMo")
            .type(ProviderType.E_WALLET)
            .build();
    CreateWalletRequest request =
        new CreateWalletRequest(
            "Sai loại", WalletType.BANK, momoId, BigDecimal.ZERO, false, null, null, null);

    when(userRepository.findByIdForUpdate(userId)).thenReturn(Optional.of(user));
    when(providerRepository.findById(momoId)).thenReturn(Optional.of(momo));

    assertThatThrownBy(() -> walletService.createWallet(userId, request))
        .isInstanceOf(BaseAppException.class)
        .extracting("errorCode")
        .isEqualTo(WalletErrorCode.PROVIDER_TYPE_MISMATCH);
  }

  @Test
  @DisplayName("createWallet rejects CASH wallet when providerId is provided")
  void shouldRejectCashWalletWithProviderId() {
    CreateWalletRequest request =
        new CreateWalletRequest(
            "Tiền mặt",
            WalletType.CASH,
            UUID.randomUUID(),
            new BigDecimal("100000"),
            false,
            null,
            null,
            null);

    when(userRepository.findByIdForUpdate(userId)).thenReturn(Optional.of(user));

    assertThatThrownBy(() -> walletService.createWallet(userId, request))
        .isInstanceOf(BaseAppException.class)
        .extracting("errorCode")
        .isEqualTo(WalletErrorCode.PROVIDER_NOT_ALLOWED_FOR_WALLET_TYPE);
  }

  @Test
  @DisplayName("createWallet validates PIGGY_BANK rules and clamps progressPercent cleanly")
  void shouldCreatePiggyBankAndClampProgress() {
    CreateWalletRequest invalidDefault =
        new CreateWalletRequest(
            "Du lịch",
            WalletType.PIGGY_BANK,
            null,
            new BigDecimal("2000000"),
            true,
            new BigDecimal("10000000"),
            LocalDate.of(2026, 12, 31),
            "Palmtree");
    when(userRepository.findByIdForUpdate(userId)).thenReturn(Optional.of(user));

    assertThatThrownBy(() -> walletService.createWallet(userId, invalidDefault))
        .isInstanceOf(BaseAppException.class)
        .extracting("errorCode")
        .isEqualTo(WalletErrorCode.PIGGY_BANK_CANNOT_BE_DEFAULT);

    CreateWalletRequest missingTarget =
        new CreateWalletRequest(
            "Du lịch", WalletType.PIGGY_BANK, null, BigDecimal.ZERO, false, null, null, null);
    assertThatThrownBy(() -> walletService.createWallet(userId, missingTarget))
        .isInstanceOf(BaseAppException.class)
        .extracting("errorCode")
        .isEqualTo(WalletErrorCode.PIGGY_BANK_TARGET_REQUIRED);

    CreateWalletRequest validPiggy =
        new CreateWalletRequest(
            "Du lịch Đà Lạt",
            WalletType.PIGGY_BANK,
            null,
            new BigDecimal("2000000.00"),
            false,
            new BigDecimal("10000000.00"),
            LocalDate.of(2026, 12, 31),
            "Palmtree");
    when(walletRepository.saveAndFlush(any(Wallet.class)))
        .thenAnswer(
            inv -> {
              Wallet w = inv.getArgument(0);
              w.setId(UUID.randomUUID());
              return w;
            });

    WalletResponse created = walletService.createWallet(userId, validPiggy);
    assertThat(created.isDefault()).isFalse();
    assertThat(created.progressPercent()).isEqualByComparingTo("20.00");

    // Verify clamping >100% and <0% via getWallets
    Wallet overTarget =
        Wallet.builder()
            .id(UUID.randomUUID())
            .user(user)
            .name("Vượt mục tiêu")
            .type(WalletType.PIGGY_BANK)
            .balance(new BigDecimal("15000000.00"))
            .targetAmount(new BigDecimal("10000000.00"))
            .build();
    Wallet negativePiggy =
        Wallet.builder()
            .id(UUID.randomUUID())
            .user(user)
            .name("Âm")
            .type(WalletType.PIGGY_BANK)
            .balance(new BigDecimal("-50000.00"))
            .targetAmount(new BigDecimal("10000000.00"))
            .build();

    when(walletRepository.findAllActiveByUserIdWithProvider(userId, WalletType.PIGGY_BANK))
        .thenReturn(List.of(overTarget, negativePiggy));

    WalletListResponse list = walletService.getWallets(userId, WalletType.PIGGY_BANK);
    assertThat(list.totalCount()).isEqualTo(2);
    assertThat(list.totalBalance()).isEqualByComparingTo("14950000.00");
    assertThat(list.wallets().get(0).progressPercent()).isEqualByComparingTo("100.00");
    assertThat(list.wallets().get(1).progressPercent()).isEqualByComparingTo("0.00");
  }

  @Test
  @DisplayName("createWallet with isDefault=true clears previous default wallets")
  void shouldClearExistingDefaultWhenCreatingNewDefaultWallet() {
    CreateWalletRequest request =
        new CreateWalletRequest(
            "Tiền mặt mới",
            WalletType.CASH,
            null,
            new BigDecimal("500000"),
            true,
            null,
            null,
            null);
    when(userRepository.findByIdForUpdate(userId)).thenReturn(Optional.of(user));
    when(walletRepository.saveAndFlush(any(Wallet.class)))
        .thenAnswer(
            inv -> {
              Wallet w = inv.getArgument(0);
              w.setId(UUID.randomUUID());
              return w;
            });

    WalletResponse response = walletService.createWallet(userId, request);

    verify(walletRepository).clearDefaultByUserId(userId);
    assertThat(response.isDefault()).isTrue();
  }

  @Test
  @DisplayName(
      "updateWallet & setDefaultWallet return 409 WALLET_ARCHIVED for archived wallet and 404 for unknown")
  void shouldDistinguishArchivedVsNotFoundOnWritePaths() {
    UUID archivedId = UUID.randomUUID();
    Wallet archived =
        Wallet.builder()
            .id(archivedId)
            .user(user)
            .name("Ví cũ")
            .type(WalletType.CASH)
            .isArchived(true)
            .build();
    when(userRepository.findByIdForUpdate(userId)).thenReturn(Optional.of(user));
    when(walletRepository.findByIdAndUserIdForUpdateAnyArchiveState(archivedId, userId))
        .thenReturn(Optional.of(archived));

    UpdateWalletRequest req = new UpdateWalletRequest("Tên mới", null, null, null, null);
    assertThatThrownBy(() -> walletService.updateWallet(userId, archivedId, req))
        .isInstanceOf(BaseAppException.class)
        .extracting("errorCode")
        .isEqualTo(WalletErrorCode.WALLET_ARCHIVED);

    assertThatThrownBy(() -> walletService.setDefaultWallet(userId, archivedId))
        .isInstanceOf(BaseAppException.class)
        .extracting("errorCode")
        .isEqualTo(WalletErrorCode.WALLET_ARCHIVED);

    UUID unknownId = UUID.randomUUID();
    when(walletRepository.findByIdAndUserIdForUpdateAnyArchiveState(unknownId, userId))
        .thenReturn(Optional.empty());
    assertThatThrownBy(() -> walletService.setDefaultWallet(userId, unknownId))
        .isInstanceOf(BaseAppException.class)
        .extracting("errorCode")
        .isEqualTo(WalletErrorCode.WALLET_NOT_FOUND);
  }

  @Test
  @DisplayName("setDefaultWallet rejects PIGGY_BANK with WALLET_205")
  void shouldRejectSettingPiggyBankAsDefault() {
    UUID piggyId = UUID.randomUUID();
    Wallet piggy =
        Wallet.builder()
            .id(piggyId)
            .user(user)
            .name("Heo đất")
            .type(WalletType.PIGGY_BANK)
            .targetAmount(new BigDecimal("5000000"))
            .isArchived(false)
            .build();
    when(userRepository.findByIdForUpdate(userId)).thenReturn(Optional.of(user));
    when(walletRepository.findByIdAndUserIdForUpdateAnyArchiveState(piggyId, userId))
        .thenReturn(Optional.of(piggy));

    assertThatThrownBy(() -> walletService.setDefaultWallet(userId, piggyId))
        .isInstanceOf(BaseAppException.class)
        .extracting("errorCode")
        .isEqualTo(WalletErrorCode.PIGGY_BANK_CANNOT_BE_DEFAULT);
  }

  @Test
  @DisplayName("archiveWallet blocks when active COLLECTING split bill exists")
  void shouldBlockArchiveWhenActiveSplitBillExists() {
    UUID walletId = UUID.randomUUID();
    Wallet wallet =
        Wallet.builder()
            .id(walletId)
            .user(user)
            .name("VCB")
            .type(WalletType.BANK)
            .isDefault(true)
            .isArchived(false)
            .build();
    when(userRepository.findByIdForUpdate(userId)).thenReturn(Optional.of(user));
    when(walletRepository.findByIdAndUserIdForUpdateAnyArchiveState(walletId, userId))
        .thenReturn(Optional.of(wallet));
    when(splitBillRepository.existsByReceivingWalletIdAndStatus(
            walletId, SplitBillStatus.COLLECTING))
        .thenReturn(true);

    assertThatThrownBy(() -> walletService.archiveWallet(userId, walletId))
        .isInstanceOf(BaseAppException.class)
        .extracting("errorCode")
        .isEqualTo(WalletErrorCode.WALLET_HAS_ACTIVE_SPLIT_BILL);

    verify(recurringTransactionRepository, never()).deactivateAllByWalletId(any());
  }

  @Test
  @DisplayName(
      "archiveWallet deactivates recurring transactions, archives wallet, and reassigns default")
  void shouldArchiveDefaultWalletAndReassignDefault() {
    UUID walletId = UUID.randomUUID();
    Wallet defaultWallet =
        Wallet.builder()
            .id(walletId)
            .user(user)
            .name("VCB")
            .type(WalletType.BANK)
            .isDefault(true)
            .isArchived(false)
            .build();
    Wallet fallbackWallet =
        Wallet.builder()
            .id(UUID.randomUUID())
            .user(user)
            .name("Tiền mặt")
            .type(WalletType.CASH)
            .isDefault(false)
            .isArchived(false)
            .build();

    when(userRepository.findByIdForUpdate(userId)).thenReturn(Optional.of(user));
    when(walletRepository.findByIdAndUserIdForUpdateAnyArchiveState(walletId, userId))
        .thenReturn(Optional.of(defaultWallet));
    when(splitBillRepository.existsByReceivingWalletIdAndStatus(
            walletId, SplitBillStatus.COLLECTING))
        .thenReturn(false);
    when(walletRepository.findFirstByUserIdAndIsArchivedFalseAndTypeNotOrderByUpdatedAtDesc(
            userId, WalletType.PIGGY_BANK))
        .thenReturn(Optional.of(fallbackWallet));

    walletService.archiveWallet(userId, walletId);

    verify(recurringTransactionRepository).deactivateAllByWalletId(walletId);
    assertThat(defaultWallet.isArchived()).isTrue();
    assertThat(defaultWallet.isDefault()).isFalse();
    assertThat(fallbackWallet.isDefault()).isTrue();
    verify(walletRepository).save(fallbackWallet);
  }

  @Test
  @DisplayName("createWallet rejects PIGGY_BANK targetAmount with >2 decimals with WALLET_206")
  void shouldRejectTargetAmountWithMoreThanTwoDecimals() {
    CreateWalletRequest badScale =
        new CreateWalletRequest(
            "Heo đất",
            WalletType.PIGGY_BANK,
            null,
            BigDecimal.ZERO,
            false,
            new BigDecimal("1000.005"),
            null,
            null);
    when(userRepository.findByIdForUpdate(userId)).thenReturn(Optional.of(user));

    assertThatThrownBy(() -> walletService.createWallet(userId, badScale))
        .isInstanceOf(BaseAppException.class)
        .extracting("errorCode")
        .isEqualTo(WalletErrorCode.PIGGY_BANK_TARGET_REQUIRED);
  }

  @Test
  @DisplayName(
      "getWallets empty returns scale-2 0.00 totalBalance, and updateWallet null iconUrl clears icon")
  void shouldReturnScale2ZeroBalanceAndClearNullableIconUrl() {
    when(walletRepository.findAllActiveByUserIdWithProvider(userId, null)).thenReturn(List.of());
    WalletListResponse empty = walletService.getWallets(userId, null);
    assertThat(empty.totalBalance()).isEqualTo(new BigDecimal("0.00"));

    UUID walletId = UUID.randomUUID();
    Wallet existing =
        Wallet.builder()
            .id(walletId)
            .user(user)
            .name("Ví cũ")
            .type(WalletType.CASH)
            .balance(new BigDecimal("100000.00"))
            .iconUrl("old-icon")
            .isArchived(false)
            .build();
    when(userRepository.findByIdForUpdate(userId)).thenReturn(Optional.of(user));
    when(walletRepository.findByIdAndUserIdForUpdateAnyArchiveState(walletId, userId))
        .thenReturn(Optional.of(existing));
    when(walletRepository.saveAndFlush(any(Wallet.class))).thenAnswer(inv -> inv.getArgument(0));

    WalletResponse updated =
        walletService.updateWallet(
            userId, walletId, new UpdateWalletRequest("Ví mới", null, null, null, null));
    assertThat(updated.iconUrl()).isNull();
  }
}
