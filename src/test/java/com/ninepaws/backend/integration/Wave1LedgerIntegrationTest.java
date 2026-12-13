package com.ninepaws.backend.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ninepaws.backend.dtos.category.CreateCategoryRequest;
import com.ninepaws.backend.dtos.provider.ProviderResponse;
import com.ninepaws.backend.dtos.transaction.CreateTransactionRequest;
import com.ninepaws.backend.dtos.transaction.MonthlyTransactionHistoryResponse;
import com.ninepaws.backend.dtos.transaction.QuickChangeCategoryRequest;
import com.ninepaws.backend.dtos.transaction.UpdateTransactionRequest;
import com.ninepaws.backend.dtos.wallet.CreateWalletRequest;
import com.ninepaws.backend.dtos.wallet.WalletResponse;
import com.ninepaws.backend.entities.BillParticipant;
import com.ninepaws.backend.entities.SplitBill;
import com.ninepaws.backend.entities.Transaction;
import com.ninepaws.backend.entities.User;
import com.ninepaws.backend.entities.Wallet;
import com.ninepaws.backend.enums.AuthProvider;
import com.ninepaws.backend.enums.ParticipantPaymentStatus;
import com.ninepaws.backend.enums.ProviderType;
import com.ninepaws.backend.enums.SplitBillStatus;
import com.ninepaws.backend.enums.SplitMethod;
import com.ninepaws.backend.enums.TransactionSource;
import com.ninepaws.backend.enums.TransactionType;
import com.ninepaws.backend.enums.WalletType;
import com.ninepaws.backend.events.TransactionChangedEvent;
import com.ninepaws.backend.exceptions.BaseAppException;
import com.ninepaws.backend.exceptions.error.CategoryErrorCode;
import com.ninepaws.backend.exceptions.error.TransactionErrorCode;
import com.ninepaws.backend.exceptions.error.WalletErrorCode;
import com.ninepaws.backend.repositories.BillParticipantRepository;
import com.ninepaws.backend.repositories.SplitBillRepository;
import com.ninepaws.backend.repositories.TransactionRepository;
import com.ninepaws.backend.repositories.UserRepository;
import com.ninepaws.backend.repositories.WalletRepository;
import com.ninepaws.backend.services.CategoryService;
import com.ninepaws.backend.services.ProviderService;
import com.ninepaws.backend.services.TransactionService;
import com.ninepaws.backend.services.WalletService;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.event.EventListener;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Transactional
class Wave1LedgerIntegrationTest {

  @TestConfiguration
  static class EventCaptureConfig {
    @Bean
    EventRecorder eventRecorder() {
      return new EventRecorder();
    }
  }

  static class EventRecorder {
    private final List<TransactionChangedEvent> events = new ArrayList<>();

    @EventListener
    public void onTransactionChanged(TransactionChangedEvent event) {
      events.add(event);
    }

    public List<TransactionChangedEvent> getEvents() {
      return events;
    }

    public void clear() {
      events.clear();
    }
  }

  @Autowired private ProviderService providerService;
  @Autowired private WalletService walletService;
  @Autowired private CategoryService categoryService;
  @Autowired private TransactionService transactionService;
  @Autowired private UserRepository userRepository;
  @Autowired private WalletRepository walletRepository;
  @Autowired private TransactionRepository transactionRepository;
  @Autowired private SplitBillRepository splitBillRepository;
  @Autowired private BillParticipantRepository billParticipantRepository;
  @Autowired private EventRecorder eventRecorder;

  private User userA;
  private User userB;

  @BeforeEach
  void setUp() {
    eventRecorder.clear();
    userA =
        userRepository.saveAndFlush(
            User.builder()
                .fullName("Mai Nguyễn")
                .email("wave1.usera@ninepaws.com")
                .authProvider(AuthProvider.LOCAL)
                .emailVerified(true)
                .build());
    userB =
        userRepository.saveAndFlush(
            User.builder()
                .fullName("Tiến Trần")
                .email("wave1.userb@ninepaws.com")
                .authProvider(AuthProvider.LOCAL)
                .emailVerified(true)
                .build());
  }

  @Test
  @DisplayName(
      "Wave 1 E2E: Providers -> Wallets/PiggyBank -> Categories -> Ledger Balance Sync, Events, Archive & Isolation")
  void shouldExecuteFullWave1LifecycleOnPostgres() {
    // 1. Providers Master Data (84 total, VCB & MoMo present)
    List<ProviderResponse> allProviders = providerService.getProviders(null, false, null);
    assertThat(allProviders).hasSize(84);
    ProviderResponse vcb =
        providerService.getProviders(ProviderType.BANK, true, "VCB").stream()
            .filter(p -> p.code().equals("VCB"))
            .findFirst()
            .orElseThrow();
    ProviderResponse momo =
        providerService.getProviders(ProviderType.E_WALLET, false, "MOMO").stream()
            .filter(p -> p.code().equals("MOMO"))
            .findFirst()
            .orElseThrow();

    // 2. Wallets & Piggy Bank
    WalletResponse vcbWallet =
        walletService.createWallet(
            userA.getId(),
            new CreateWalletRequest(
                "Tài khoản chính",
                WalletType.BANK,
                vcb.id(),
                new BigDecimal("1000000.00"),
                false,
                null,
                null,
                null));
    assertThat(vcbWallet.isDefault()).isTrue();

    WalletResponse momoWallet =
        walletService.createWallet(
            userA.getId(),
            new CreateWalletRequest(
                "MoMo Ăn vặt",
                WalletType.E_WALLET,
                momo.id(),
                new BigDecimal("500000.00"),
                false,
                null,
                null,
                null));
    assertThat(momoWallet.isDefault()).isFalse();

    WalletResponse piggy =
        walletService.createWallet(
            userA.getId(),
            new CreateWalletRequest(
                "Du lịch Đà Lạt",
                WalletType.PIGGY_BANK,
                null,
                new BigDecimal("2000000.00"),
                false,
                new BigDecimal("10000000.00"),
                LocalDate.of(2026, 12, 31),
                "Palmtree"));
    assertThat(piggy.progressPercent()).isEqualByComparingTo("20.00");

    // 3. Categories (system + custom)
    var expenseCats =
        categoryService.getCategories(userA.getId(), TransactionType.EXPENSE, true, null);
    assertThat(expenseCats).hasSize(8);
    var foodCat = expenseCats.getFirst();
    var customCat =
        categoryService.createCategory(
            userA.getId(),
            new CreateCategoryRequest("Nuôi Miu", TransactionType.EXPENSE, null, "Cat", "#FF6B35"));

    // System category is read-only
    assertThatThrownBy(() -> categoryService.deleteCategory(userA.getId(), foodCat.id()))
        .isInstanceOf(BaseAppException.class)
        .extracting("errorCode")
        .isEqualTo(CategoryErrorCode.SYSTEM_CATEGORY_READ_ONLY);

    // 4. Create Expense at UTC+7 midnight boundary (2026-09-30T17:30:00Z = 2026-10-01 00:30+07)
    var tx1 =
        transactionService.createManualTransaction(
            userA.getId(),
            new CreateTransactionRequest(
                vcbWallet.id(),
                foodCat.id(),
                TransactionType.EXPENSE,
                new BigDecimal("65000.00"),
                "Phở đêm đầu tháng",
                Instant.parse("2026-09-30T17:30:00Z")));

    assertThat(walletService.getWalletById(userA.getId(), vcbWallet.id()).balance())
        .isEqualByComparingTo("935000.00");
    assertThat(eventRecorder.getEvents()).hasSize(1);
    assertThat(eventRecorder.getEvents().getFirst().affectedYearMonths())
        .containsExactly(YearMonth.of(2026, 10));

    // 5. Update transaction: switch wallet VCB -> MoMo & change amount 65k -> 100k
    transactionService.updateTransaction(
        userA.getId(),
        tx1.id(),
        new UpdateTransactionRequest(
            momoWallet.id(),
            foodCat.id(),
            TransactionType.EXPENSE,
            new BigDecimal("100000.00"),
            "Phở + Trà sữa",
            Instant.parse("2026-09-30T17:30:00Z")));

    assertThat(walletService.getWalletById(userA.getId(), vcbWallet.id()).balance())
        .isEqualByComparingTo("1000000.00");
    assertThat(walletService.getWalletById(userA.getId(), momoWallet.id()).balance())
        .isEqualByComparingTo("400000.00");

    // 6. Quick change category -> customCat (balance untouched, event emitted)
    transactionService.quickChangeCategory(
        userA.getId(), tx1.id(), new QuickChangeCategoryRequest(customCat.id()));
    assertThat(walletService.getWalletById(userA.getId(), momoWallet.id()).balance())
        .isEqualByComparingTo("400000.00");

    // Custom category in use cannot be deleted
    assertThatThrownBy(() -> categoryService.deleteCategory(userA.getId(), customCat.id()))
        .isInstanceOf(BaseAppException.class)
        .extracting("errorCode")
        .isEqualTo(CategoryErrorCode.CATEGORY_IN_USE);

    // 7. Monthly History groups boundary tx into 2026-10-01
    MonthlyTransactionHistoryResponse octHistory =
        transactionService.getMonthlyHistory(userA.getId(), 10, 2026, null, null, null, null);
    assertThat(octHistory.totalCount()).isEqualTo(1);
    assertThat(octHistory.dailyGroups()).hasSize(1);
    assertThat(octHistory.dailyGroups().getFirst().date()).isEqualTo(LocalDate.of(2026, 10, 1));
    assertThat(octHistory.dailyGroups().getFirst().totalExpense())
        .isEqualByComparingTo("100000.00");

    // 8. Cross-tenant isolation: User B cannot access User A's wallet, category, or transaction
    assertThatThrownBy(() -> walletService.getWalletById(userB.getId(), vcbWallet.id()))
        .isInstanceOf(BaseAppException.class)
        .extracting("errorCode")
        .isEqualTo(WalletErrorCode.WALLET_NOT_FOUND);
    assertThatThrownBy(() -> transactionService.getTransactionById(userB.getId(), tx1.id()))
        .isInstanceOf(BaseAppException.class)
        .extracting("errorCode")
        .isEqualTo(TransactionErrorCode.TRANSACTION_NOT_FOUND);

    // 9. Split-bill settlement immutability check
    Wallet managedMomo = walletRepository.findById(momoWallet.id()).orElseThrow();
    var incomeDebtCat =
        categoryService
            .getCategories(userA.getId(), TransactionType.INCOME, null, "Thu nợ bill")
            .getFirst();
    Transaction splitSettlementTx =
        transactionRepository.saveAndFlush(
            Transaction.builder()
                .wallet(managedMomo)
                .category(
                    categoryService
                        .getCategories(userA.getId(), TransactionType.INCOME, null, "Thu nợ bill")
                        .stream()
                        .findFirst()
                        .map(
                            c ->
                                com.ninepaws.backend.entities.Category.builder().id(c.id()).build())
                        .orElseThrow())
                .type(TransactionType.INCOME)
                .amount(new BigDecimal("370000.00"))
                .note("Lẩu Haidilao (Nam)")
                .transactionDate(Instant.parse("2026-10-05T09:05:00Z"))
                .source(TransactionSource.SPLIT_BILL)
                .build());
    SplitBill bill =
        splitBillRepository.saveAndFlush(
            SplitBill.builder()
                .receivingWallet(managedMomo)
                .title("Lẩu Haidilao")
                .totalAmount(new BigDecimal("740000.00"))
                .splitMethod(SplitMethod.EQUAL)
                .eventDate(Instant.parse("2026-10-05T12:00:00Z"))
                .vietqrBankBin("970436")
                .vietqrAccountNo("1029384756")
                .vietqrAccountName("NGUYEN THI MAI")
                .shareToken("tok_wave1_e2e_test_123456")
                .status(SplitBillStatus.COLLECTING)
                .build());
    billParticipantRepository.saveAndFlush(
        BillParticipant.builder()
            .bill(bill)
            .transaction(splitSettlementTx)
            .name("Nam")
            .isHost(false)
            .amountOwed(new BigDecimal("370000.00"))
            .paymentStatus(ParticipantPaymentStatus.PAID_TRANSFER)
            .build());

    // Cannot delete or edit split-bill settlement directly
    assertThatThrownBy(
            () -> transactionService.deleteTransaction(userA.getId(), splitSettlementTx.getId()))
        .isInstanceOf(BaseAppException.class)
        .extracting("errorCode")
        .isEqualTo(TransactionErrorCode.SPLIT_BILL_SETTLEMENT_IMMUTABLE);

    // Cannot archive MoMo wallet while SplitBill is COLLECTING
    assertThatThrownBy(() -> walletService.archiveWallet(userA.getId(), momoWallet.id()))
        .isInstanceOf(BaseAppException.class)
        .extracting("errorCode")
        .isEqualTo(WalletErrorCode.WALLET_HAS_ACTIVE_SPLIT_BILL);

    // 10. Archive VCB default wallet -> MoMo becomes default; new tx on archived VCB returns 409
    // WALLET_ARCHIVED
    walletService.archiveWallet(userA.getId(), vcbWallet.id());
    assertThat(walletService.getWalletById(userA.getId(), momoWallet.id()).isDefault()).isTrue();
    assertThatThrownBy(
            () ->
                transactionService.createManualTransaction(
                    userA.getId(),
                    new CreateTransactionRequest(
                        vcbWallet.id(),
                        foodCat.id(),
                        TransactionType.EXPENSE,
                        new BigDecimal("10000.00"),
                        "Test archived",
                        Instant.now())))
        .isInstanceOf(BaseAppException.class)
        .extracting("errorCode")
        .isEqualTo(WalletErrorCode.WALLET_ARCHIVED);

    assertThat(incomeDebtCat.name()).isEqualTo("Thu nợ bill");
  }
}
