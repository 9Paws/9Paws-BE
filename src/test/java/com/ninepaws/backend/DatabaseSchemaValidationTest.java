package com.ninepaws.backend;

import static org.assertj.core.api.Assertions.assertThat;

import com.ninepaws.backend.entities.BillItem;
import com.ninepaws.backend.entities.BillItemShare;
import com.ninepaws.backend.entities.BillParticipant;
import com.ninepaws.backend.entities.Budget;
import com.ninepaws.backend.entities.ChatMessage;
import com.ninepaws.backend.entities.Notification;
import com.ninepaws.backend.entities.Provider;
import com.ninepaws.backend.entities.RecurringTransaction;
import com.ninepaws.backend.entities.SplitBill;
import com.ninepaws.backend.entities.Transaction;
import com.ninepaws.backend.entities.User;
import com.ninepaws.backend.entities.Wallet;
import com.ninepaws.backend.enums.AuthProvider;
import com.ninepaws.backend.enums.ChatMode;
import com.ninepaws.backend.enums.ChatSender;
import com.ninepaws.backend.enums.NotificationActionStatus;
import com.ninepaws.backend.enums.NotificationType;
import com.ninepaws.backend.enums.ParticipantPaymentStatus;
import com.ninepaws.backend.enums.ProviderType;
import com.ninepaws.backend.enums.RecurringFrequency;
import com.ninepaws.backend.enums.SplitBillStatus;
import com.ninepaws.backend.enums.SplitMethod;
import com.ninepaws.backend.enums.TransactionSource;
import com.ninepaws.backend.enums.TransactionType;
import com.ninepaws.backend.enums.WalletType;
import com.ninepaws.backend.repositories.BillItemRepository;
import com.ninepaws.backend.repositories.BillItemShareRepository;
import com.ninepaws.backend.repositories.BillParticipantRepository;
import com.ninepaws.backend.repositories.BudgetRepository;
import com.ninepaws.backend.repositories.CategoryRepository;
import com.ninepaws.backend.repositories.ChatMessageRepository;
import com.ninepaws.backend.repositories.NotificationRepository;
import com.ninepaws.backend.repositories.ProviderRepository;
import com.ninepaws.backend.repositories.RecurringTransactionRepository;
import com.ninepaws.backend.repositories.SplitBillRepository;
import com.ninepaws.backend.repositories.TransactionRepository;
import com.ninepaws.backend.repositories.UserRepository;
import com.ninepaws.backend.repositories.WalletRepository;
import com.ninepaws.backend.utils.QueryUtils;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Transactional
class DatabaseSchemaValidationTest {

  @Autowired private ProviderRepository providerRepository;

  @Autowired private CategoryRepository categoryRepository;

  @Autowired private UserRepository userRepository;

  @Autowired private WalletRepository walletRepository;

  @Autowired private TransactionRepository transactionRepository;

  @Autowired private SplitBillRepository splitBillRepository;

  @Autowired private RecurringTransactionRepository recurringTransactionRepository;

  @Autowired private BillParticipantRepository billParticipantRepository;

  @Autowired private BudgetRepository budgetRepository;

  @Autowired private NotificationRepository notificationRepository;

  @Autowired private BillItemRepository billItemRepository;

  @Autowired private BillItemShareRepository billItemShareRepository;

  @Autowired private ChatMessageRepository chatMessageRepository;

  @Test
  @DisplayName("V2 Seed: Providers are seeded correctly with bank and e-wallet master data")
  void shouldHaveSeedProviders() {
    List<Provider> providers = providerRepository.findAll();
    assertThat(providers).isNotEmpty();
    assertThat(providers).hasSizeGreaterThanOrEqualTo(11);

    assertThat(providerRepository.findByCode("VCB")).isPresent();
    assertThat(providerRepository.findByCode("MOMO")).isPresent();
  }

  @Test
  @DisplayName("V2 Seed: System default categories are seeded (user_id IS NULL)")
  void shouldHaveSystemDefaultCategories() {
    var systemCategories = categoryRepository.findByUserIdIsNull();
    assertThat(systemCategories).isNotEmpty();
    assertThat(systemCategories).hasSizeGreaterThanOrEqualTo(13);

    var expenseCategories =
        categoryRepository.findAllAvailableForUserAndType(null, TransactionType.EXPENSE);
    assertThat(expenseCategories).anyMatch(c -> c.getName().equals("Ẩm thực"));

    var incomeCategories =
        categoryRepository.findAllAvailableForUserAndType(null, TransactionType.INCOME);
    assertThat(incomeCategories).anyMatch(c -> c.getName().equals("Tiền lương"));
  }

  @Test
  @DisplayName(
      "JPA Auditing & Transitive Entities: Can persist User and Wallet with audit timestamps")
  void shouldPersistUserAndWalletWithAuditTimestamps() {
    User user =
        User.builder()
            .fullName("Nguyễn Văn Test")
            .email("test.auditing@ninepaws.com")
            .authProvider(AuthProvider.LOCAL)
            .build();

    User savedUser = userRepository.saveAndFlush(user);
    assertThat(savedUser.getId()).isNotNull();
    assertThat(savedUser.getCreatedAt()).isNotNull();
    assertThat(savedUser.getUpdatedAt()).isNotNull();

    Wallet wallet =
        Wallet.builder()
            .user(savedUser)
            .name("Ví tiền mặt test")
            .type(WalletType.CASH)
            .balance(new BigDecimal("500000.00"))
            .build();

    Wallet savedWallet = walletRepository.saveAndFlush(wallet);
    assertThat(savedWallet.getId()).isNotNull();
    assertThat(savedWallet.getUser().getId()).isEqualTo(savedUser.getId());
    assertThat(savedWallet.getBalance()).isEqualByComparingTo("500000.00");
    assertThat(savedWallet.getCreatedAt()).isNotNull();
    assertThat(savedWallet.getUpdatedAt()).isNotNull();

    // Verify pessimistic write lock query method
    var lockedWallet =
        walletRepository.findByIdAndUserIdForUpdate(savedWallet.getId(), savedUser.getId());
    assertThat(lockedWallet).isPresent();
  }

  @Test
  @DisplayName("V3 Migration: User has oauth_id column and can query by oauthId")
  void shouldPersistAndQueryUserByOauthId() {
    User user =
        User.builder()
            .fullName("Google Test User")
            .email("google.test@ninepaws.com")
            .authProvider(AuthProvider.GOOGLE)
            .oauthId("google-sub-123456789")
            .emailVerified(true)
            .build();

    userRepository.saveAndFlush(user);

    assertThat(userRepository.findByOauthId("google-sub-123456789")).isPresent();
    assertThat(userRepository.existsByOauthId("google-sub-123456789")).isTrue();
    assertThat(userRepository.findByOauthId("non-existent-sub")).isEmpty();
  }

  @Test
  @DisplayName(
      "Wave 1 Repositories: Provider search, category queries, wallet locks & ledger filters execute cleanly on PostgreSQL")
  void shouldExecuteWave1RepositoryQueriesAgainstPostgres() {
    List<Provider> allProviders = providerRepository.searchProviders(null, false, null);
    assertThat(allProviders).hasSize(84);

    List<Provider> ewallets =
        providerRepository.searchProviders(ProviderType.E_WALLET, false, null);
    assertThat(ewallets).hasSize(21);

    List<Provider> vcb = providerRepository.searchProviders(ProviderType.BANK, true, "vietcom");
    assertThat(vcb).extracting(Provider::getCode).contains("VCB");
    assertThat(
            providerRepository.searchProviders(null, false, QueryUtils.normalizeAndEscapeLike("%")))
        .isEmpty();

    User user =
        userRepository.saveAndFlush(
            User.builder()
                .fullName("Repo Query User")
                .email("repo.query@ninepaws.com")
                .authProvider(AuthProvider.LOCAL)
                .build());

    var popularExpenses =
        categoryRepository.searchAvailableForUser(
            user.getId(), TransactionType.EXPENSE, true, null);
    assertThat(popularExpenses).hasSize(8);
    assertThat(
            categoryRepository.searchAvailableForUser(
                user.getId(), null, null, QueryUtils.normalizeAndEscapeLike("_")))
        .isEmpty();

    assertThat(
            categoryRepository.existsDuplicateNameForUserAndType(
                user.getId(), "ẩm thực", TransactionType.EXPENSE, null))
        .isTrue();

    Wallet wallet =
        walletRepository.saveAndFlush(
            Wallet.builder()
                .user(user)
                .name("Ví chính")
                .type(WalletType.CASH)
                .balance(new BigDecimal("500000.00"))
                .isDefault(true)
                .build());

    assertThat(walletRepository.findAllActiveByUserIdWithProvider(user.getId(), null)).hasSize(1);
    assertThat(
            walletRepository.findByIdAndUserIdForUpdateAnyArchiveState(
                wallet.getId(), user.getId()))
        .isPresent();
    assertThat(walletRepository.existsByUserIdAndIsArchivedFalseAndIsDefaultTrue(user.getId()))
        .isTrue();

    var foodCategory = popularExpenses.getFirst();
    Transaction tx =
        transactionRepository.saveAndFlush(
            Transaction.builder()
                .wallet(wallet)
                .category(foodCategory)
                .type(TransactionType.EXPENSE)
                .amount(new BigDecimal("55000.00"))
                .note("Bún bò Huế")
                .transactionDate(Instant.parse("2026-10-05T05:00:00Z"))
                .source(TransactionSource.MANUAL)
                .build());

    List<Transaction> history =
        transactionRepository.findMonthlyHistory(
            user.getId(),
            Instant.parse("2026-09-30T17:00:00Z"),
            Instant.parse("2026-10-31T17:00:00Z"),
            TransactionType.EXPENSE,
            foodCategory.getId(),
            wallet.getId(),
            "bún bò");
    assertThat(history).hasSize(1);
    assertThat(history.getFirst().getId()).isEqualTo(tx.getId());

    assertThat(transactionRepository.existsByCategoryId(foodCategory.getId())).isTrue();
    assertThat(
            splitBillRepository.existsByReceivingWalletIdAndStatus(
                wallet.getId(), SplitBillStatus.COLLECTING))
        .isFalse();
    assertThat(recurringTransactionRepository.deactivateAllByWalletId(wallet.getId())).isZero();
    assertThat(recurringTransactionRepository.existsByCategoryId(foodCategory.getId())).isFalse();
    assertThat(billParticipantRepository.existsByTransactionId(tx.getId())).isFalse();

    assertThat(walletRepository.clearDefaultByUserId(user.getId())).isEqualTo(1);
  }

  @Test
  @DisplayName(
      "Wave 2 Repositories: PostgreSQL aggregate projections, UTC+7 year boundary, budget locks, and alert dedup execute cleanly")
  void shouldExecuteWave2RepositoryQueriesAgainstPostgres() {
    User user =
        userRepository.saveAndFlush(
            User.builder()
                .fullName("Wave 2 Repo User")
                .email("wave2.repo@ninepaws.com")
                .authProvider(AuthProvider.LOCAL)
                .build());

    Wallet activeWallet =
        walletRepository.saveAndFlush(
            Wallet.builder()
                .user(user)
                .name("Ví chính")
                .type(WalletType.CASH)
                .balance(new BigDecimal("1000000.00"))
                .isDefault(true)
                .build());

    Wallet archivedWallet =
        walletRepository.saveAndFlush(
            Wallet.builder()
                .user(user)
                .name("Ví đã lưu trữ")
                .type(WalletType.CASH)
                .balance(new BigDecimal("0.00"))
                .isArchived(true)
                .build());

    var expenses =
        categoryRepository.findAllAvailableForUserAndType(user.getId(), TransactionType.EXPENSE);
    var incomes =
        categoryRepository.findAllAvailableForUserAndType(user.getId(), TransactionType.INCOME);
    var food = expenses.get(0);
    var transport = expenses.get(1);
    var salary = incomes.get(0);

    // Dec 31, 2025 23:30 +07:00
    transactionRepository.saveAndFlush(
        Transaction.builder()
            .wallet(activeWallet)
            .category(food)
            .type(TransactionType.EXPENSE)
            .amount(new BigDecimal("50000.00"))
            .transactionDate(Instant.parse("2025-12-31T16:30:00Z"))
            .source(TransactionSource.MANUAL)
            .build());

    // Jan 1, 2026 00:30 +07:00 on archived wallet!
    transactionRepository.saveAndFlush(
        Transaction.builder()
            .wallet(archivedWallet)
            .category(food)
            .type(TransactionType.EXPENSE)
            .amount(new BigDecimal("100000.00"))
            .transactionDate(Instant.parse("2025-12-31T17:30:00Z"))
            .source(TransactionSource.MANUAL)
            .build());

    // Jan 15, 2026 12:00 +07:00
    transactionRepository.saveAndFlush(
        Transaction.builder()
            .wallet(activeWallet)
            .category(transport)
            .type(TransactionType.EXPENSE)
            .amount(new BigDecimal("200000.00"))
            .transactionDate(Instant.parse("2026-01-15T05:00:00Z"))
            .source(TransactionSource.MANUAL)
            .build());

    transactionRepository.saveAndFlush(
        Transaction.builder()
            .wallet(activeWallet)
            .category(salary)
            .type(TransactionType.INCOME)
            .amount(new BigDecimal("500000.00"))
            .transactionDate(Instant.parse("2026-01-15T05:00:00Z"))
            .source(TransactionSource.MANUAL)
            .build());

    Instant janStart = Instant.parse("2025-12-31T17:00:00Z");
    Instant febStart = Instant.parse("2026-01-31T17:00:00Z");

    var typeTotals = transactionRepository.summarizeAmountsByType(user.getId(), janStart, febStart);
    assertThat(typeTotals)
        .anySatisfy(
            p -> {
              assertThat(p.getType()).isEqualTo(TransactionType.EXPENSE);
              assertThat(p.getTotalAmount()).isEqualByComparingTo("300000.00");
            })
        .anySatisfy(
            p -> {
              assertThat(p.getType()).isEqualTo(TransactionType.INCOME);
              assertThat(p.getTotalAmount()).isEqualByComparingTo("500000.00");
            });

    var categorySpending =
        transactionRepository.summarizeExpenseByCategory(user.getId(), janStart, febStart);
    assertThat(categorySpending).hasSize(2);
    assertThat(categorySpending.get(0).getCategoryId()).isEqualTo(transport.getId());
    assertThat(categorySpending.get(0).getTotalAmount()).isEqualByComparingTo("200000.00");
    assertThat(categorySpending.get(0).getTransactionCount()).isEqualTo(1L);
    assertThat(categorySpending.get(1).getCategoryId()).isEqualTo(food.getId());
    assertThat(categorySpending.get(1).getTotalAmount()).isEqualByComparingTo("100000.00");

    assertThat(transactionRepository.sumExpenseBetween(user.getId(), janStart, febStart, null))
        .isEqualByComparingTo("300000.00");
    assertThat(
            transactionRepository.sumExpenseBetween(user.getId(), janStart, febStart, food.getId()))
        .isEqualByComparingTo("100000.00");

    var buckets =
        transactionRepository.findMonthlyExpenseBuckets(
            user.getId(), Instant.parse("2025-11-30T17:00:00Z"), febStart, null);
    assertThat(buckets).hasSize(2);
    assertThat(buckets.get(0).getYear()).isEqualTo(2025);
    assertThat(buckets.get(0).getMonth()).isEqualTo(12);
    assertThat(buckets.get(0).getTotalAmount()).isEqualByComparingTo("50000.00");
    assertThat(buckets.get(1).getYear()).isEqualTo(2026);
    assertThat(buckets.get(1).getMonth()).isEqualTo(1);
    assertThat(buckets.get(1).getTotalAmount()).isEqualByComparingTo("300000.00");

    var foodBuckets =
        transactionRepository.findMonthlyExpenseBuckets(
            user.getId(), Instant.parse("2025-11-30T17:00:00Z"), febStart, food.getId());
    assertThat(foodBuckets).hasSize(2);
    assertThat(foodBuckets.get(1).getTotalAmount()).isEqualByComparingTo("100000.00");

    assertThat(
            transactionRepository.findExpenseTransactionsForBudget(
                user.getId(), janStart, febStart, null))
        .hasSize(2);
    assertThat(
            transactionRepository.findExpenseTransactionsForBudget(
                user.getId(), janStart, febStart, food.getId()))
        .hasSize(1);
    assertThat(
            transactionRepository.findLargeExpenseTransactionsForBudget(
                user.getId(), janStart, febStart, null, new BigDecimal("150000.00")))
        .hasSize(1);
    assertThat(
            transactionRepository.findTopExpenseTransactionsForBudget(
                user.getId(), janStart, febStart, null, PageRequest.of(0, 1)))
        .hasSize(1)
        .first()
        .satisfies(tx -> assertThat(tx.getAmount()).isEqualByComparingTo("200000.00"));

    Budget totalBudget =
        budgetRepository.saveAndFlush(
            Budget.builder()
                .user(user)
                .category(null)
                .month(1)
                .year(2026)
                .amountLimit(new BigDecimal("500000.00"))
                .alertThreshold(80)
                .build());
    Budget foodBudget =
        budgetRepository.saveAndFlush(
            Budget.builder()
                .user(user)
                .category(food)
                .month(1)
                .year(2026)
                .amountLimit(new BigDecimal("120000.00"))
                .alertThreshold(80)
                .build());

    assertThat(budgetRepository.findByUserIdAndMonthAndYearWithCategory(user.getId(), 1, 2026))
        .hasSize(2);
    assertThat(budgetRepository.findByIdAndUserIdWithCategory(foodBudget.getId(), user.getId()))
        .isPresent();
    assertThat(budgetRepository.findByIdAndUserIdForUpdate(foodBudget.getId(), user.getId()))
        .isPresent();
    assertThat(budgetRepository.findByIdForUpdate(totalBudget.getId())).isPresent();
    assertThat(budgetRepository.findAffectedBudgetIds(user.getId(), 1, 2026, Set.of(food.getId())))
        .containsExactlyInAnyOrder(totalBudget.getId(), foodBudget.getId());
    assertThat(budgetRepository.findTotalBudgetIds(user.getId(), 1, 2026))
        .containsExactly(totalBudget.getId());
    assertThat(budgetRepository.existsDuplicateBudget(user.getId(), null, 1, 2026)).isTrue();
    assertThat(budgetRepository.existsDuplicateBudget(user.getId(), food.getId(), 1, 2026))
        .isTrue();
    assertThat(budgetRepository.existsDuplicateBudget(user.getId(), transport.getId(), 1, 2026))
        .isFalse();

    notificationRepository.saveAndFlush(
        Notification.builder()
            .user(user)
            .budget(foodBudget)
            .type(NotificationType.BUDGET_ALERT)
            .title("[Cảnh báo ngân sách] Ăn uống đã đạt 83.3%")
            .content("Chi tiêu tháng 1 đã đạt 83.3% hạn mức.")
            .isRead(false)
            .build());

    assertThat(
            notificationRepository.existsByBudgetIdAndTypeAndTitleStartingWith(
                foodBudget.getId(), NotificationType.BUDGET_ALERT, "[Cảnh báo ngân sách] "))
        .isTrue();
    assertThat(
            notificationRepository.existsByBudgetIdAndTypeAndTitleStartingWith(
                foodBudget.getId(), NotificationType.BUDGET_ALERT, "[Vượt ngân sách] "))
        .isFalse();
  }

  @Test
  @DisplayName(
      "Wave 3 Repositories: Recurring, Notification pagination/locks, DailyReminder, SplitBill, Participants, Items & BIN lookup work on PostgreSQL")
  void shouldExecuteWave3RepositoryQueriesAgainstPostgres() {
    User user =
        userRepository.saveAndFlush(
            User.builder()
                .fullName("Wave 3 Repo User")
                .email("wave3.repo@ninepaws.com")
                .authProvider(AuthProvider.LOCAL)
                .dailyReminderEnabled(true)
                .dailyReminderTime(LocalTime.of(20, 0))
                .build());

    Provider vcb = providerRepository.findByCode("VCB").orElseThrow();
    assertThat(providerRepository.findFirstByBinCodeOrderByIdAsc(vcb.getBinCode()))
        .isPresent()
        .get()
        .extracting(Provider::getCode)
        .isEqualTo("VCB");

    Wallet wallet =
        walletRepository.saveAndFlush(
            Wallet.builder()
                .user(user)
                .provider(vcb)
                .name("VCB Chính")
                .type(WalletType.BANK)
                .balance(new BigDecimal("2000000.00"))
                .isDefault(true)
                .build());

    var billCat =
        categoryRepository
            .findAllAvailableForUserAndType(user.getId(), TransactionType.EXPENSE)
            .getFirst();

    RecurringTransaction rec =
        recurringTransactionRepository.saveAndFlush(
            RecurringTransaction.builder()
                .wallet(wallet)
                .category(billCat)
                .title("Tiền Wifi")
                .type(TransactionType.EXPENSE)
                .estimatedAmount(new BigDecimal("250000.00"))
                .frequency(RecurringFrequency.MONTHLY)
                .dayOfPeriod(15)
                .startDate(LocalDate.of(2026, 10, 1))
                .nextOccurrenceDate(LocalDate.of(2026, 10, 15))
                .isActive(true)
                .build());

    assertThat(recurringTransactionRepository.findAllByUserIdWithDetails(user.getId(), true))
        .hasSize(1);
    assertThat(
            recurringTransactionRepository.findByIdAndUserIdWithDetails(rec.getId(), user.getId()))
        .isPresent();
    assertThat(recurringTransactionRepository.findByIdAndUserIdForUpdate(rec.getId(), user.getId()))
        .isPresent();
    assertThat(recurringTransactionRepository.findByIdForUpdate(rec.getId())).isPresent();
    assertThat(recurringTransactionRepository.findDueActiveIds(LocalDate.of(2026, 10, 15)))
        .contains(rec.getId());

    Notification dueNoti =
        notificationRepository.saveAndFlush(
            Notification.builder()
                .user(user)
                .recurringTransaction(rec)
                .type(NotificationType.RECURRING_DUE)
                .title("Đến hạn: Tiền Wifi")
                .content("Khoản chi Tiền Wifi dự kiến 250.000 đ")
                .actionStatus(NotificationActionStatus.PENDING)
                .isRead(false)
                .build());

    assertThat(
            notificationRepository.findFilteredByUserId(
                user.getId(), NotificationType.RECURRING_DUE, true, PageRequest.of(0, 10)))
        .hasSize(1);
    assertThat(notificationRepository.findByIdAndUserIdForUpdate(dueNoti.getId(), user.getId()))
        .isPresent();
    assertThat(
            userRepository.findUsersNeedingDailyReminder(
                LocalTime.of(21, 0), Instant.now().minusSeconds(60), Instant.now().plusSeconds(60)))
        .extracting(User::getId)
        .contains(user.getId());

    notificationRepository.saveAndFlush(
        Notification.builder()
            .user(user)
            .type(NotificationType.DAILY_REMINDER)
            .title("Nhắc nhở ghi chép")
            .content("Bạn đừng quên ghi chép nhé")
            .isRead(false)
            .build());
    assertThat(
            userRepository.findUsersNeedingDailyReminder(
                LocalTime.of(21, 0), Instant.now().minusSeconds(60), Instant.now().plusSeconds(60)))
        .extracting(User::getId)
        .doesNotContain(user.getId());
    assertThat(notificationRepository.markAllAsReadByUserId(user.getId())).isEqualTo(2);

    SplitBill bill =
        splitBillRepository.saveAndFlush(
            SplitBill.builder()
                .receivingWallet(wallet)
                .title("Lẩu Haidilao cuối tuần")
                .tag("Ăn uống")
                .totalAmount(new BigDecimal("1000000.00"))
                .splitMethod(SplitMethod.BY_ITEM)
                .eventDate(Instant.parse("2026-10-05T12:30:00Z"))
                .locationName("Landmark 81")
                .vietqrBankBin("970436")
                .vietqrAccountNo("1029384756")
                .vietqrAccountName("NGUYEN THI MAI")
                .vietqrTransferMessage("HD HAI DI LAO")
                .shareToken("share_token_wave3_test_1234567890")
                .status(SplitBillStatus.COLLECTING)
                .build());

    BillParticipant host =
        billParticipantRepository.saveAndFlush(
            BillParticipant.builder()
                .bill(bill)
                .name("Mai")
                .isHost(true)
                .amountOwed(new BigDecimal("500000.00"))
                .paymentStatus(ParticipantPaymentStatus.PAID_BY_HOST)
                .paidAt(Instant.now())
                .build());
    BillParticipant friend =
        billParticipantRepository.saveAndFlush(
            BillParticipant.builder()
                .bill(bill)
                .name("Nam")
                .isHost(false)
                .amountOwed(new BigDecimal("500000.00"))
                .paymentStatus(ParticipantPaymentStatus.UNPAID)
                .build());

    BillItem item =
        billItemRepository.saveAndFlush(
            BillItem.builder()
                .bill(bill)
                .name("Nồi lẩu")
                .quantity(1)
                .unitPrice(new BigDecimal("1000000.00"))
                .totalPrice(new BigDecimal("1000000.00"))
                .build());
    billItemShareRepository.saveAndFlush(
        BillItemShare.builder()
            .billItem(item)
            .participant(host)
            .sharedAmount(new BigDecimal("500000.00"))
            .build());
    billItemShareRepository.saveAndFlush(
        BillItemShare.builder()
            .billItem(item)
            .participant(friend)
            .sharedAmount(new BigDecimal("500000.00"))
            .build());

    assertThat(
            splitBillRepository.findByUserIdWithFilters(
                user.getId(), SplitBillStatus.COLLECTING, "landmark", PageRequest.of(0, 10)))
        .hasSize(1);
    assertThat(splitBillRepository.findByIdAndUserIdWithWallet(bill.getId(), user.getId()))
        .isPresent();
    assertThat(splitBillRepository.findByIdAndUserIdForUpdate(bill.getId(), user.getId()))
        .isPresent();
    assertThat(splitBillRepository.findByShareTokenWithDetails(bill.getShareToken())).isPresent();
    assertThat(splitBillRepository.findByShareTokenForUpdate(bill.getShareToken())).isPresent();

    assertThat(billParticipantRepository.findByBillIdOrderByIsHostDescNameAscIdAsc(bill.getId()))
        .hasSize(2)
        .first()
        .extracting(BillParticipant::isHost)
        .isEqualTo(true);
    assertThat(
            billParticipantRepository.findByBillIdInOrderByIsHostDescNameAscIdAsc(
                List.of(bill.getId())))
        .hasSize(2);
    assertThat(billParticipantRepository.findByIdAndBillIdForUpdate(friend.getId(), bill.getId()))
        .isPresent();
    assertThat(billParticipantRepository.existsByBillIdAndTransactionIsNotNull(bill.getId()))
        .isFalse();
    assertThat(
            billParticipantRepository.existsByBillIdAndIsHostFalseAndPaymentStatus(
                bill.getId(), ParticipantPaymentStatus.UNPAID))
        .isTrue();
    assertThat(
            billParticipantRepository.existsByBillIdAndIsHostFalseAndPaymentStatusNot(
                bill.getId(), ParticipantPaymentStatus.UNPAID))
        .isFalse();
    assertThat(
            billParticipantRepository.existsByBillIdAndIsHostFalseAndPaymentStatusIn(
                bill.getId(),
                Set.of(
                    ParticipantPaymentStatus.UNPAID,
                    ParticipantPaymentStatus.PENDING_CONFIRMATION)))
        .isTrue();
    assertThat(
            billParticipantRepository.existsByBillIdAndIsHostFalseAndPaymentStatusIn(
                bill.getId(),
                Set.of(ParticipantPaymentStatus.PAID_TRANSFER, ParticipantPaymentStatus.PAID_CASH)))
        .isFalse();

    // V4 Migration: notifications split_bill_id + participant_id + SPLIT_BILL_TRANSFER_PENDING
    friend.setPaymentStatus(ParticipantPaymentStatus.PENDING_CONFIRMATION);
    billParticipantRepository.saveAndFlush(friend);
    Notification transferPendingNoti =
        notificationRepository.saveAndFlush(
            Notification.builder()
                .user(user)
                .splitBill(bill)
                .billParticipant(friend)
                .type(NotificationType.SPLIT_BILL_TRANSFER_PENDING)
                .title("Nam báo đã chuyển khoản")
                .content("Nam báo đã chuyển 500.000 đ.")
                .actionStatus(NotificationActionStatus.PENDING)
                .isRead(false)
                .build());
    var splitNotiPage =
        notificationRepository.findFilteredByUserId(
            user.getId(),
            NotificationType.SPLIT_BILL_TRANSFER_PENDING,
            true,
            PageRequest.of(0, 10));
    assertThat(splitNotiPage.getContent()).hasSize(1);
    assertThat(splitNotiPage.getContent().getFirst().getSplitBill().getId())
        .isEqualTo(bill.getId());
    assertThat(splitNotiPage.getContent().getFirst().getBillParticipant().getId())
        .isEqualTo(friend.getId());
    assertThat(
            notificationRepository.updatePendingSplitBillNotifications(
                user.getId(), bill.getId(), friend.getId(), NotificationActionStatus.CONFIRMED))
        .isEqualTo(1);
    var updatedTransferNoti =
        notificationRepository
            .findByIdAndUserId(transferPendingNoti.getId(), user.getId())
            .orElseThrow();
    assertThat(updatedTransferNoti.getActionStatus()).isEqualTo(NotificationActionStatus.CONFIRMED);
    assertThat(updatedTransferNoti.isRead()).isTrue();

    assertThat(billItemRepository.findByBillIdOrderByNameAscIdAsc(bill.getId())).hasSize(1);
    assertThat(billItemShareRepository.findByBillIdWithDetails(bill.getId())).hasSize(2);
  }

  @Test
  @DisplayName(
      "Wave 4 Repositories: PostgreSQL JSONB metadata, chat history pagination, locks, and mode deletion execute cleanly")
  void shouldExecuteWave4RepositoryQueriesAgainstPostgres() {
    User user =
        userRepository.saveAndFlush(
            User.builder()
                .fullName("Wave 4 Repo User")
                .email("wave4.repo@ninepaws.com")
                .authProvider(AuthProvider.LOCAL)
                .build());

    Wallet wallet =
        walletRepository.saveAndFlush(
            Wallet.builder()
                .user(user)
                .name("Ví VCB")
                .type(WalletType.CASH)
                .balance(new BigDecimal("1000000.00"))
                .isDefault(true)
                .build());
    var foodCat =
        categoryRepository
            .findAllAvailableForUserAndType(user.getId(), TransactionType.EXPENSE)
            .getFirst();
    Transaction tx =
        transactionRepository.saveAndFlush(
            Transaction.builder()
                .wallet(wallet)
                .category(foodCat)
                .type(TransactionType.EXPENSE)
                .amount(new BigDecimal("55000.00"))
                .note("Bún bò Huế")
                .transactionDate(Instant.now())
                .source(TransactionSource.AI_CHAT)
                .build());

    ChatMessage advisorUserMsg =
        chatMessageRepository.saveAndFlush(
            ChatMessage.builder()
                .user(user)
                .sender(ChatSender.USER)
                .chatMode(ChatMode.ADVISOR_RAG)
                .content("Tháng này tiêu bao nhiêu?")
                .build());
    ChatMessage advisorBotMsg =
        chatMessageRepository.saveAndFlush(
            ChatMessage.builder()
                .user(user)
                .sender(ChatSender.BOT)
                .chatMode(ChatMode.ADVISOR_RAG)
                .content("Bạn đã chi 55.000 đ")
                .metadata(Map.of("advice", "Tiết kiệm thêm nhé"))
                .build());

    ChatMessage draftBotMsg =
        chatMessageRepository.saveAndFlush(
            ChatMessage.builder()
                .user(user)
                .sender(ChatSender.BOT)
                .chatMode(ChatMode.ADD_TRANSACTION)
                .content("Đã tạo thẻ nháp")
                .confirmedTransaction(tx)
                .metadata(Map.of("draftStatus", "CONFIRMED", "amount", 55000.00))
                .build());

    assertThat(advisorUserMsg.getId()).isNotNull();
    assertThat(advisorBotMsg.getId()).isNotNull();

    assertThat(chatMessageRepository.findHistoryByUserId(user.getId(), null, PageRequest.of(0, 10)))
        .hasSize(3);
    assertThat(
            chatMessageRepository.findHistoryByUserId(
                user.getId(), ChatMode.ADD_TRANSACTION, PageRequest.of(0, 10)))
        .hasSize(1);

    List<ChatMessage> recentAdvisor =
        chatMessageRepository.findRecentByUserIdAndChatMode(
            user.getId(), ChatMode.ADVISOR_RAG, PageRequest.of(0, 5));
    assertThat(recentAdvisor).hasSize(2);

    assertThat(chatMessageRepository.findByIdAndUserIdForUpdate(draftBotMsg.getId(), user.getId()))
        .isPresent();

    assertThat(
            chatMessageRepository.deleteByUserIdAndChatMode(user.getId(), ChatMode.ADD_TRANSACTION))
        .isEqualTo(1);
    assertThat(chatMessageRepository.deleteByUserId(user.getId())).isEqualTo(2);
  }
}
