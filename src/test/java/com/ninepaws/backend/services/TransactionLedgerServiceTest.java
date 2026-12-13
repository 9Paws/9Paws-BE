package com.ninepaws.backend.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ninepaws.backend.dtos.transaction.UpdateTransactionRequest;
import com.ninepaws.backend.entities.Category;
import com.ninepaws.backend.entities.Transaction;
import com.ninepaws.backend.entities.User;
import com.ninepaws.backend.entities.Wallet;
import com.ninepaws.backend.enums.TransactionSource;
import com.ninepaws.backend.enums.TransactionType;
import com.ninepaws.backend.enums.WalletType;
import com.ninepaws.backend.events.TransactionChangedEvent;
import com.ninepaws.backend.exceptions.BaseAppException;
import com.ninepaws.backend.exceptions.error.CategoryErrorCode;
import com.ninepaws.backend.exceptions.error.TransactionErrorCode;
import com.ninepaws.backend.exceptions.error.WalletErrorCode;
import com.ninepaws.backend.repositories.BillParticipantRepository;
import com.ninepaws.backend.repositories.CategoryRepository;
import com.ninepaws.backend.repositories.TransactionRepository;
import com.ninepaws.backend.repositories.WalletRepository;
import com.ninepaws.backend.services.impl.TransactionLedgerServiceImpl;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.YearMonth;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

@ExtendWith(MockitoExtension.class)
class TransactionLedgerServiceTest {

  @Mock private WalletRepository walletRepository;
  @Mock private CategoryRepository categoryRepository;
  @Mock private TransactionRepository transactionRepository;
  @Mock private BillParticipantRepository billParticipantRepository;
  @Mock private ApplicationEventPublisher eventPublisher;

  @InjectMocks private TransactionLedgerServiceImpl ledgerService;

  private final UUID userId = UUID.randomUUID();
  private final User user = User.builder().id(userId).fullName("Mai").email("mai@test.com").build();

  @Test
  @DisplayName(
      "recordTransaction EXPENSE subtracts balance (allows negative) and publishes TransactionChangedEvent")
  void shouldRecordExpenseAllowNegativeAndPublishEvent() {
    UUID walletId = UUID.randomUUID();
    UUID catId = UUID.randomUUID();
    Wallet wallet =
        Wallet.builder()
            .id(walletId)
            .user(user)
            .name("Tiền mặt")
            .type(WalletType.CASH)
            .balance(new BigDecimal("20000.00"))
            .isArchived(false)
            .build();
    Category food =
        Category.builder().id(catId).name("Ẩm thực").type(TransactionType.EXPENSE).build();

    when(walletRepository.findByIdAndUserIdForUpdateAnyArchiveState(walletId, userId))
        .thenReturn(Optional.of(wallet));
    when(categoryRepository.findAvailableByIdForUser(catId, userId)).thenReturn(Optional.of(food));
    when(transactionRepository.saveAndFlush(any(Transaction.class)))
        .thenAnswer(inv -> inv.getArgument(0));

    // 2026-09-30T17:30:00Z == 2026-10-01T00:30:00+07:00 -> YearMonth 2026-10
    Transaction saved =
        ledgerService.recordTransaction(
            userId,
            walletId,
            catId,
            TransactionType.EXPENSE,
            new BigDecimal("55000.00"),
            "Bún bò",
            Instant.parse("2026-09-30T17:30:00Z"),
            TransactionSource.MANUAL);

    assertThat(wallet.getBalance()).isEqualByComparingTo("-35000.00");
    assertThat(saved.getSource()).isEqualTo(TransactionSource.MANUAL);

    ArgumentCaptor<TransactionChangedEvent> eventCaptor =
        ArgumentCaptor.forClass(TransactionChangedEvent.class);
    verify(eventPublisher).publishEvent(eventCaptor.capture());
    assertThat(eventCaptor.getValue().userId()).isEqualTo(userId);
    assertThat(eventCaptor.getValue().affectedCategoryIds()).containsExactly(catId);
    assertThat(eventCaptor.getValue().affectedYearMonths()).containsExactly(YearMonth.of(2026, 10));
  }

  @Test
  @DisplayName("recordTransaction INCOME adds balance and does not publish budget event")
  void shouldRecordIncomeWithoutBudgetEvent() {
    UUID walletId = UUID.randomUUID();
    UUID catId = UUID.randomUUID();
    Wallet wallet =
        Wallet.builder()
            .id(walletId)
            .user(user)
            .type(WalletType.BANK)
            .balance(new BigDecimal("100000.00"))
            .isArchived(false)
            .build();
    Category salary =
        Category.builder().id(catId).name("Tiền lương").type(TransactionType.INCOME).build();

    when(walletRepository.findByIdAndUserIdForUpdateAnyArchiveState(walletId, userId))
        .thenReturn(Optional.of(wallet));
    when(categoryRepository.findAvailableByIdForUser(catId, userId))
        .thenReturn(Optional.of(salary));
    when(transactionRepository.saveAndFlush(any(Transaction.class)))
        .thenAnswer(inv -> inv.getArgument(0));

    ledgerService.recordTransaction(
        userId,
        walletId,
        catId,
        TransactionType.INCOME,
        new BigDecimal("24500000.00"),
        "Lương",
        Instant.now(),
        TransactionSource.MANUAL);

    assertThat(wallet.getBalance()).isEqualByComparingTo("24600000.00");
    verify(eventPublisher, never()).publishEvent(any());
  }

  @Test
  @DisplayName("recordTransaction rejects archived wallet (409) and mismatched category type (400)")
  void shouldRejectArchivedWalletAndMismatchedCategoryType() {
    UUID archivedWalletId = UUID.randomUUID();
    Wallet archived =
        Wallet.builder()
            .id(archivedWalletId)
            .user(user)
            .type(WalletType.CASH)
            .isArchived(true)
            .build();
    when(walletRepository.findByIdAndUserIdForUpdateAnyArchiveState(archivedWalletId, userId))
        .thenReturn(Optional.of(archived));

    assertThatThrownBy(
            () ->
                ledgerService.recordTransaction(
                    userId,
                    archivedWalletId,
                    UUID.randomUUID(),
                    TransactionType.EXPENSE,
                    new BigDecimal("10000"),
                    null,
                    Instant.now(),
                    TransactionSource.MANUAL))
        .isInstanceOf(BaseAppException.class)
        .extracting("errorCode")
        .isEqualTo(WalletErrorCode.WALLET_ARCHIVED);

    UUID activeWalletId = UUID.randomUUID();
    UUID incomeCatId = UUID.randomUUID();
    Wallet active =
        Wallet.builder()
            .id(activeWalletId)
            .user(user)
            .type(WalletType.CASH)
            .balance(BigDecimal.ZERO)
            .isArchived(false)
            .build();
    Category incomeCat =
        Category.builder().id(incomeCatId).name("Lương").type(TransactionType.INCOME).build();

    when(walletRepository.findByIdAndUserIdForUpdateAnyArchiveState(activeWalletId, userId))
        .thenReturn(Optional.of(active));
    when(categoryRepository.findAvailableByIdForUser(incomeCatId, userId))
        .thenReturn(Optional.of(incomeCat));

    assertThatThrownBy(
            () ->
                ledgerService.recordTransaction(
                    userId,
                    activeWalletId,
                    incomeCatId,
                    TransactionType.EXPENSE,
                    new BigDecimal("10000"),
                    null,
                    Instant.now(),
                    TransactionSource.MANUAL))
        .isInstanceOf(BaseAppException.class)
        .extracting("errorCode")
        .isEqualTo(CategoryErrorCode.CATEGORY_TYPE_MISMATCH);
  }

  @Test
  @DisplayName(
      "updateTransaction switching wallets locks in ascending UUID order and updates both balances")
  void shouldLockTwoWalletsInAscendingUuidOrderOnWalletSwitch() {
    UUID smallerId = UUID.fromString("00000000-0000-0000-0000-000000000001");
    UUID largerId = UUID.fromString("ffffffff-ffff-ffff-ffff-ffffffffffff");
    UUID catId = UUID.randomUUID();
    UUID txId = UUID.randomUUID();

    Wallet oldWallet =
        Wallet.builder()
            .id(largerId)
            .user(user)
            .name("VCB")
            .type(WalletType.BANK)
            .balance(new BigDecimal("945000.00"))
            .isArchived(false)
            .build();
    Wallet newWallet =
        Wallet.builder()
            .id(smallerId)
            .user(user)
            .name("MoMo")
            .type(WalletType.E_WALLET)
            .balance(new BigDecimal("500000.00"))
            .isArchived(false)
            .build();
    Category food =
        Category.builder().id(catId).name("Ẩm thực").type(TransactionType.EXPENSE).build();
    Transaction existingTx =
        Transaction.builder()
            .id(txId)
            .wallet(oldWallet)
            .category(food)
            .type(TransactionType.EXPENSE)
            .amount(new BigDecimal("55000.00"))
            .note("Bún bò")
            .transactionDate(Instant.parse("2026-10-05T05:00:00Z"))
            .source(TransactionSource.MANUAL)
            .build();

    when(transactionRepository.findByIdAndUserIdForUpdate(txId, userId))
        .thenReturn(Optional.of(existingTx));
    when(billParticipantRepository.existsByTransactionId(txId)).thenReturn(false);
    when(walletRepository.findByIdAndUserIdForUpdateAnyArchiveState(smallerId, userId))
        .thenReturn(Optional.of(newWallet));
    when(walletRepository.findByIdAndUserIdForUpdateAnyArchiveState(largerId, userId))
        .thenReturn(Optional.of(oldWallet));
    when(categoryRepository.findAvailableByIdForUser(catId, userId)).thenReturn(Optional.of(food));
    when(transactionRepository.saveAndFlush(any(Transaction.class)))
        .thenAnswer(inv -> inv.getArgument(0));

    UpdateTransactionRequest req =
        new UpdateTransactionRequest(
            smallerId,
            catId,
            TransactionType.EXPENSE,
            new BigDecimal("70000.00"),
            "Bún bò đặc biệt",
            Instant.parse("2026-10-05T06:00:00Z"));

    ledgerService.updateTransaction(userId, txId, req);

    // Deadlock prevention: MUST lock Transaction first, then smallerId before largerId!
    InOrder order = inOrder(transactionRepository, walletRepository);
    order.verify(transactionRepository).findByIdAndUserIdForUpdate(txId, userId);
    order.verify(walletRepository).findByIdAndUserIdForUpdateAnyArchiveState(smallerId, userId);
    order.verify(walletRepository).findByIdAndUserIdForUpdateAnyArchiveState(largerId, userId);

    // oldWallet: 945,000 + 55,000 = 1,000,000; newWallet: 500,000 - 70,000 = 430,000
    assertThat(oldWallet.getBalance()).isEqualByComparingTo("1000000.00");
    assertThat(newWallet.getBalance()).isEqualByComparingTo("430000.00");
    assertThat(existingTx.getWallet()).isSameAs(newWallet);
  }

  @Test
  @DisplayName(
      "updateTransaction allows editing existing transaction on archived wallet if wallet does not change")
  void shouldAllowUpdatingTransactionOnSameArchivedWallet() {
    UUID walletId = UUID.randomUUID();
    UUID catId = UUID.randomUUID();
    UUID txId = UUID.randomUUID();
    Wallet archivedWallet =
        Wallet.builder()
            .id(walletId)
            .user(user)
            .type(WalletType.CASH)
            .balance(new BigDecimal("100000.00"))
            .isArchived(true)
            .build();
    Category food =
        Category.builder().id(catId).name("Ẩm thực").type(TransactionType.EXPENSE).build();
    Transaction tx =
        Transaction.builder()
            .id(txId)
            .wallet(archivedWallet)
            .category(food)
            .type(TransactionType.EXPENSE)
            .amount(new BigDecimal("50000.00"))
            .transactionDate(Instant.parse("2026-10-05T05:00:00Z"))
            .source(TransactionSource.MANUAL)
            .build();

    when(transactionRepository.findByIdAndUserIdForUpdate(txId, userId))
        .thenReturn(Optional.of(tx));
    when(billParticipantRepository.existsByTransactionId(txId)).thenReturn(false);
    when(walletRepository.findByIdAndUserIdForUpdateAnyArchiveState(walletId, userId))
        .thenReturn(Optional.of(archivedWallet));
    when(categoryRepository.findAvailableByIdForUser(catId, userId)).thenReturn(Optional.of(food));
    when(transactionRepository.saveAndFlush(any(Transaction.class)))
        .thenAnswer(inv -> inv.getArgument(0));

    UpdateTransactionRequest req =
        new UpdateTransactionRequest(
            null,
            catId,
            TransactionType.EXPENSE,
            new BigDecimal("60000.00"),
            "Updated",
            Instant.parse("2026-10-05T05:00:00Z"));

    ledgerService.updateTransaction(userId, txId, req);

    assertThat(archivedWallet.getBalance()).isEqualByComparingTo("90000.00");
  }

  @Test
  @DisplayName(
      "Split-bill settlement transactions reject direct update, quickChangeCategory, and delete (409 TX_403)")
  void shouldRejectDirectMutationsOnSplitBillSettlementTransaction() {
    UUID txId = UUID.randomUUID();
    Transaction tx =
        Transaction.builder()
            .id(txId)
            .wallet(Wallet.builder().id(UUID.randomUUID()).user(user).build())
            .category(Category.builder().id(UUID.randomUUID()).type(TransactionType.INCOME).build())
            .type(TransactionType.INCOME)
            .amount(new BigDecimal("370000.00"))
            .source(TransactionSource.SPLIT_BILL)
            .build();

    when(transactionRepository.findByIdAndUserIdForUpdate(txId, userId))
        .thenReturn(Optional.of(tx));
    when(billParticipantRepository.existsByTransactionId(txId)).thenReturn(true);

    UpdateTransactionRequest req =
        new UpdateTransactionRequest(
            null,
            UUID.randomUUID(),
            TransactionType.INCOME,
            new BigDecimal("100000"),
            null,
            Instant.now());

    assertThatThrownBy(() -> ledgerService.updateTransaction(userId, txId, req))
        .isInstanceOf(BaseAppException.class)
        .extracting("errorCode")
        .isEqualTo(TransactionErrorCode.SPLIT_BILL_SETTLEMENT_IMMUTABLE);

    assertThatThrownBy(() -> ledgerService.quickChangeCategory(userId, txId, UUID.randomUUID()))
        .isInstanceOf(BaseAppException.class)
        .extracting("errorCode")
        .isEqualTo(TransactionErrorCode.SPLIT_BILL_SETTLEMENT_IMMUTABLE);

    assertThatThrownBy(() -> ledgerService.deleteTransaction(userId, txId, false))
        .isInstanceOf(BaseAppException.class)
        .extracting("errorCode")
        .isEqualTo(TransactionErrorCode.SPLIT_BILL_SETTLEMENT_IMMUTABLE);
  }

  @Test
  @DisplayName(
      "quickChangeCategory updates category without mutating balance and emits event for both categories")
  void shouldQuickChangeCategoryAndEmitEvent() {
    UUID txId = UUID.randomUUID();
    UUID oldCatId = UUID.randomUUID();
    UUID newCatId = UUID.randomUUID();
    Wallet wallet =
        Wallet.builder()
            .id(UUID.randomUUID())
            .user(user)
            .balance(new BigDecimal("500000.00"))
            .build();
    Category oldCat = Category.builder().id(oldCatId).type(TransactionType.EXPENSE).build();
    Category newCat = Category.builder().id(newCatId).type(TransactionType.EXPENSE).build();
    Transaction tx =
        Transaction.builder()
            .id(txId)
            .wallet(wallet)
            .category(oldCat)
            .type(TransactionType.EXPENSE)
            .amount(new BigDecimal("50000.00"))
            .transactionDate(Instant.parse("2026-10-05T05:00:00Z"))
            .source(TransactionSource.MANUAL)
            .build();

    when(transactionRepository.findByIdAndUserIdForUpdate(txId, userId))
        .thenReturn(Optional.of(tx));
    when(billParticipantRepository.existsByTransactionId(txId)).thenReturn(false);
    when(categoryRepository.findAvailableByIdForUser(newCatId, userId))
        .thenReturn(Optional.of(newCat));
    when(transactionRepository.saveAndFlush(any(Transaction.class)))
        .thenAnswer(inv -> inv.getArgument(0));

    ledgerService.quickChangeCategory(userId, txId, newCatId);

    assertThat(tx.getCategory()).isSameAs(newCat);
    assertThat(wallet.getBalance()).isEqualByComparingTo("500000.00");

    ArgumentCaptor<TransactionChangedEvent> captor =
        ArgumentCaptor.forClass(TransactionChangedEvent.class);
    verify(eventPublisher).publishEvent(captor.capture());
    assertThat(captor.getValue().affectedCategoryIds())
        .containsExactlyInAnyOrder(oldCatId, newCatId);
  }

  @Test
  @DisplayName("deleteTransaction reverts wallet balance and deletes transaction")
  void shouldRevertBalanceAndDeleteTransaction() {
    UUID txId = UUID.randomUUID();
    UUID walletId = UUID.randomUUID();
    UUID catId = UUID.randomUUID();
    Wallet wallet =
        Wallet.builder()
            .id(walletId)
            .user(user)
            .balance(new BigDecimal("445000.00"))
            .isArchived(false)
            .build();
    Transaction tx =
        Transaction.builder()
            .id(txId)
            .wallet(wallet)
            .category(Category.builder().id(catId).type(TransactionType.EXPENSE).build())
            .type(TransactionType.EXPENSE)
            .amount(new BigDecimal("55000.00"))
            .transactionDate(Instant.parse("2026-10-05T05:00:00Z"))
            .source(TransactionSource.MANUAL)
            .build();

    when(transactionRepository.findByIdAndUserIdForUpdate(txId, userId))
        .thenReturn(Optional.of(tx));
    when(billParticipantRepository.existsByTransactionId(txId)).thenReturn(false);
    when(walletRepository.findByIdAndUserIdForUpdateAnyArchiveState(walletId, userId))
        .thenReturn(Optional.of(wallet));

    ledgerService.deleteTransaction(userId, txId, false);

    assertThat(wallet.getBalance()).isEqualByComparingTo("500000.00");
    verify(transactionRepository).delete(tx);
    verify(eventPublisher).publishEvent(any(TransactionChangedEvent.class));
  }

  @Test
  @DisplayName(
      "updateTransaction rejects switching to an archived targetWallet with 409 WALLET_204")
  void shouldRejectSwitchingToArchivedTargetWallet() {
    UUID oldWalletId = UUID.fromString("00000000-0000-0000-0000-000000000001");
    UUID archivedTargetId = UUID.fromString("00000000-0000-0000-0000-000000000002");
    UUID catId = UUID.randomUUID();
    UUID txId = UUID.randomUUID();

    Wallet oldWallet =
        Wallet.builder()
            .id(oldWalletId)
            .user(user)
            .type(WalletType.CASH)
            .balance(new BigDecimal("500000.00"))
            .isArchived(false)
            .build();
    Wallet archivedTarget =
        Wallet.builder()
            .id(archivedTargetId)
            .user(user)
            .type(WalletType.BANK)
            .balance(BigDecimal.ZERO)
            .isArchived(true)
            .build();
    Category food = Category.builder().id(catId).type(TransactionType.EXPENSE).build();
    Transaction tx =
        Transaction.builder()
            .id(txId)
            .wallet(oldWallet)
            .category(food)
            .type(TransactionType.EXPENSE)
            .amount(new BigDecimal("50000.00"))
            .transactionDate(Instant.parse("2026-10-05T05:00:00Z"))
            .source(TransactionSource.MANUAL)
            .build();

    when(transactionRepository.findByIdAndUserIdForUpdate(txId, userId))
        .thenReturn(Optional.of(tx));
    when(billParticipantRepository.existsByTransactionId(txId)).thenReturn(false);
    when(categoryRepository.findAvailableByIdForUser(catId, userId)).thenReturn(Optional.of(food));
    when(walletRepository.findByIdAndUserIdForUpdateAnyArchiveState(oldWalletId, userId))
        .thenReturn(Optional.of(oldWallet));
    when(walletRepository.findByIdAndUserIdForUpdateAnyArchiveState(archivedTargetId, userId))
        .thenReturn(Optional.of(archivedTarget));

    UpdateTransactionRequest req =
        new UpdateTransactionRequest(
            archivedTargetId,
            catId,
            TransactionType.EXPENSE,
            new BigDecimal("50000.00"),
            "Đổi sang ví archived",
            Instant.parse("2026-10-05T05:00:00Z"));

    assertThatThrownBy(() -> ledgerService.updateTransaction(userId, txId, req))
        .isInstanceOf(BaseAppException.class)
        .extracting("errorCode")
        .isEqualTo(WalletErrorCode.WALLET_ARCHIVED);
  }

  @Test
  @DisplayName("deleteTransaction succeeds on an already-archived wallet and restores balance")
  void shouldDeleteTransactionOnArchivedWallet() {
    UUID txId = UUID.randomUUID();
    UUID walletId = UUID.randomUUID();
    Wallet archivedWallet =
        Wallet.builder()
            .id(walletId)
            .user(user)
            .balance(new BigDecimal("100000.00"))
            .isArchived(true)
            .build();
    Transaction tx =
        Transaction.builder()
            .id(txId)
            .wallet(archivedWallet)
            .category(
                Category.builder().id(UUID.randomUUID()).type(TransactionType.EXPENSE).build())
            .type(TransactionType.EXPENSE)
            .amount(new BigDecimal("25000.00"))
            .transactionDate(Instant.parse("2026-10-05T05:00:00Z"))
            .source(TransactionSource.MANUAL)
            .build();

    when(transactionRepository.findByIdAndUserIdForUpdate(txId, userId))
        .thenReturn(Optional.of(tx));
    when(billParticipantRepository.existsByTransactionId(txId)).thenReturn(false);
    when(walletRepository.findByIdAndUserIdForUpdateAnyArchiveState(walletId, userId))
        .thenReturn(Optional.of(archivedWallet));

    ledgerService.deleteTransaction(userId, txId, false);

    assertThat(archivedWallet.getBalance()).isEqualByComparingTo("125000.00");
    InOrder deleteOrder = inOrder(transactionRepository, eventPublisher);
    deleteOrder.verify(transactionRepository).delete(tx);
    deleteOrder.verify(transactionRepository).flush();
    deleteOrder.verify(eventPublisher).publishEvent(any(TransactionChangedEvent.class));
  }

  @Test
  @DisplayName("recordTransaction rejects scale > 2 or amount < 0.01 with TX_402")
  void shouldRejectSubCentAmountPrecision() {
    assertThatThrownBy(
            () ->
                ledgerService.recordTransaction(
                    userId,
                    UUID.randomUUID(),
                    UUID.randomUUID(),
                    TransactionType.EXPENSE,
                    new BigDecimal("0.001"),
                    null,
                    Instant.now(),
                    TransactionSource.MANUAL))
        .isInstanceOf(BaseAppException.class)
        .extracting("errorCode")
        .isEqualTo(TransactionErrorCode.TRANSACTION_AMOUNT_INVALID);

    assertThatThrownBy(
            () ->
                ledgerService.recordTransaction(
                    userId,
                    UUID.randomUUID(),
                    UUID.randomUUID(),
                    TransactionType.EXPENSE,
                    new BigDecimal("100.004"),
                    null,
                    Instant.now(),
                    TransactionSource.MANUAL))
        .isInstanceOf(BaseAppException.class)
        .extracting("errorCode")
        .isEqualTo(TransactionErrorCode.TRANSACTION_AMOUNT_INVALID);
  }
}
