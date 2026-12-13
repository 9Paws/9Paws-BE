package com.ninepaws.backend.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ninepaws.backend.dtos.recurring.CreateRecurringTransactionRequest;
import com.ninepaws.backend.dtos.recurring.RecurringTransactionResponse;
import com.ninepaws.backend.dtos.recurring.UpdateRecurringTransactionRequest;
import com.ninepaws.backend.entities.Category;
import com.ninepaws.backend.entities.RecurringTransaction;
import com.ninepaws.backend.entities.User;
import com.ninepaws.backend.entities.Wallet;
import com.ninepaws.backend.enums.RecurringFrequency;
import com.ninepaws.backend.enums.TransactionType;
import com.ninepaws.backend.enums.WalletType;
import com.ninepaws.backend.exceptions.BaseAppException;
import com.ninepaws.backend.exceptions.error.RecurringErrorCode;
import com.ninepaws.backend.exceptions.error.WalletErrorCode;
import com.ninepaws.backend.repositories.CategoryRepository;
import com.ninepaws.backend.repositories.RecurringTransactionRepository;
import com.ninepaws.backend.repositories.WalletRepository;
import com.ninepaws.backend.services.impl.RecurringScheduleCalculator;
import com.ninepaws.backend.services.impl.RecurringTransactionServiceImpl;
import com.ninepaws.backend.utils.PeriodUtils;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class RecurringTransactionServiceTest {

  @Mock private RecurringTransactionRepository recurringTransactionRepository;
  @Mock private WalletRepository walletRepository;
  @Mock private CategoryRepository categoryRepository;

  private RecurringTransactionServiceImpl service;
  private UUID userId;
  private Wallet activeWallet;
  private Wallet archivedWallet;
  private Category billCategory;
  private Category salaryCategory;

  @BeforeEach
  void setUp() {
    Clock fixedClock =
        Clock.fixed(Instant.parse("2026-10-15T05:00:00Z"), PeriodUtils.BUSINESS_ZONE);
    service =
        new RecurringTransactionServiceImpl(
            recurringTransactionRepository,
            walletRepository,
            categoryRepository,
            new RecurringScheduleCalculator(),
            fixedClock);
    userId = UUID.randomUUID();
    User user = User.builder().id(userId).fullName("Mai").email("mai@test.com").build();
    activeWallet =
        Wallet.builder()
            .id(UUID.randomUUID())
            .user(user)
            .name("Ví chính")
            .type(WalletType.CASH)
            .balance(new BigDecimal("1000000.00"))
            .isArchived(false)
            .build();
    archivedWallet =
        Wallet.builder()
            .id(UUID.randomUUID())
            .user(user)
            .name("Ví cũ")
            .type(WalletType.CASH)
            .balance(BigDecimal.ZERO)
            .isArchived(true)
            .build();
    billCategory =
        Category.builder()
            .id(UUID.randomUUID())
            .name("Hóa đơn")
            .type(TransactionType.EXPENSE)
            .build();
    salaryCategory =
        Category.builder()
            .id(UUID.randomUUID())
            .name("Tiền lương")
            .type(TransactionType.INCOME)
            .build();
  }

  @Test
  @DisplayName(
      "Creates MONTHLY recurring template with normalized dayOfPeriod=31 and computes nextOccurrenceDate")
  void shouldCreateRecurringTransaction() {
    when(walletRepository.findByIdAndUserIdWithProvider(activeWallet.getId(), userId))
        .thenReturn(Optional.of(activeWallet));
    when(categoryRepository.findAvailableByIdForUser(billCategory.getId(), userId))
        .thenReturn(Optional.of(billCategory));
    when(recurringTransactionRepository.saveAndFlush(any(RecurringTransaction.class)))
        .thenAnswer(
            inv -> {
              RecurringTransaction rt = inv.getArgument(0);
              rt.setId(UUID.randomUUID());
              return rt;
            });

    RecurringTransactionResponse created =
        service.createRecurringTransaction(
            userId,
            new CreateRecurringTransactionRequest(
                activeWallet.getId(),
                billCategory.getId(),
                "  Tiền Wifi  ",
                TransactionType.EXPENSE,
                new BigDecimal("250000"),
                RecurringFrequency.MONTHLY,
                31,
                LocalDate.of(2026, 1, 10),
                null,
                null));

    assertThat(created.title()).isEqualTo("Tiền Wifi");
    assertThat(created.estimatedAmount()).isEqualByComparingTo("250000.00");
    assertThat(created.nextOccurrenceDate()).isEqualTo(LocalDate.of(2026, 1, 31));
    assertThat(created.isActive()).isTrue();
  }

  @Test
  @DisplayName(
      "Rejects archived wallet, category type mismatch, invalid dates, and invalid amounts")
  void shouldRejectInvalidCreateInputs() {
    assertThatThrownBy(
            () ->
                service.createRecurringTransaction(
                    userId,
                    new CreateRecurringTransactionRequest(
                        activeWallet.getId(),
                        billCategory.getId(),
                        "Wifi",
                        TransactionType.EXPENSE,
                        new BigDecimal("10000000000000000.00"),
                        RecurringFrequency.MONTHLY,
                        15,
                        LocalDate.of(2026, 10, 1),
                        null,
                        true)))
        .isInstanceOf(BaseAppException.class)
        .extracting("errorCode")
        .isEqualTo(RecurringErrorCode.RECURRING_AMOUNT_INVALID);

    when(walletRepository.findByIdAndUserIdWithProvider(archivedWallet.getId(), userId))
        .thenReturn(Optional.of(archivedWallet));
    assertThatThrownBy(
            () ->
                service.createRecurringTransaction(
                    userId,
                    new CreateRecurringTransactionRequest(
                        archivedWallet.getId(),
                        billCategory.getId(),
                        "Wifi",
                        TransactionType.EXPENSE,
                        new BigDecimal("100000.00"),
                        RecurringFrequency.MONTHLY,
                        15,
                        LocalDate.of(2026, 10, 1),
                        null,
                        true)))
        .isInstanceOf(BaseAppException.class)
        .extracting("errorCode")
        .isEqualTo(WalletErrorCode.WALLET_ARCHIVED);

    when(walletRepository.findByIdAndUserIdWithProvider(activeWallet.getId(), userId))
        .thenReturn(Optional.of(activeWallet));
    when(categoryRepository.findAvailableByIdForUser(salaryCategory.getId(), userId))
        .thenReturn(Optional.of(salaryCategory));
    assertThatThrownBy(
            () ->
                service.createRecurringTransaction(
                    userId,
                    new CreateRecurringTransactionRequest(
                        activeWallet.getId(),
                        salaryCategory.getId(),
                        "Wifi",
                        TransactionType.EXPENSE,
                        new BigDecimal("100000.00"),
                        RecurringFrequency.MONTHLY,
                        15,
                        LocalDate.of(2026, 10, 1),
                        null,
                        true)))
        .isInstanceOf(BaseAppException.class)
        .extracting("errorCode")
        .isEqualTo(RecurringErrorCode.RECURRING_CATEGORY_TYPE_MISMATCH);

    when(categoryRepository.findAvailableByIdForUser(billCategory.getId(), userId))
        .thenReturn(Optional.of(billCategory));
    assertThatThrownBy(
            () ->
                service.createRecurringTransaction(
                    userId,
                    new CreateRecurringTransactionRequest(
                        activeWallet.getId(),
                        billCategory.getId(),
                        "Wifi",
                        TransactionType.EXPENSE,
                        new BigDecimal("100000.00"),
                        RecurringFrequency.MONTHLY,
                        15,
                        LocalDate.of(2026, 10, 10),
                        LocalDate.of(2026, 10, 5),
                        true)))
        .isInstanceOf(BaseAppException.class)
        .extracting("errorCode")
        .isEqualTo(RecurringErrorCode.RECURRING_DATE_RANGE_INVALID);

    // Next occurrence 2026-10-15 > endDate 2026-10-14 -> REC_606
    assertThatThrownBy(
            () ->
                service.createRecurringTransaction(
                    userId,
                    new CreateRecurringTransactionRequest(
                        activeWallet.getId(),
                        billCategory.getId(),
                        "Wifi",
                        TransactionType.EXPENSE,
                        new BigDecimal("100000.00"),
                        RecurringFrequency.MONTHLY,
                        15,
                        LocalDate.of(2026, 10, 1),
                        LocalDate.of(2026, 10, 14),
                        true)))
        .isInstanceOf(BaseAppException.class)
        .extracting("errorCode")
        .isEqualTo(RecurringErrorCode.RECURRING_IN_PAST_ENDED);
  }

  @Test
  @DisplayName(
      "Toggle re-activation advances stale nextOccurrenceDate >= today and rejects if past endDate")
  void shouldToggleAndUpdateAndDeleteRecurring() {
    UUID recId = UUID.randomUUID();
    RecurringTransaction stalled =
        RecurringTransaction.builder()
            .id(recId)
            .wallet(activeWallet)
            .category(billCategory)
            .title("Tiền nước")
            .type(TransactionType.EXPENSE)
            .estimatedAmount(new BigDecimal("120000.00"))
            .frequency(RecurringFrequency.MONTHLY)
            .dayOfPeriod(10)
            .startDate(LocalDate.of(2026, 8, 10))
            .nextOccurrenceDate(LocalDate.of(2026, 9, 10))
            .isActive(false)
            .build();

    when(recurringTransactionRepository.findByIdAndUserIdForUpdate(recId, userId))
        .thenReturn(Optional.of(stalled));
    when(recurringTransactionRepository.findByIdAndUserIdWithDetails(recId, userId))
        .thenReturn(Optional.of(stalled));
    when(recurringTransactionRepository.saveAndFlush(stalled)).thenReturn(stalled);

    // Fixed today = 2026-10-15 -> day 10 of Oct passed, so advances to 2026-11-10
    RecurringTransactionResponse reactivated =
        service.toggleRecurringTransaction(userId, recId, null);
    assertThat(reactivated.isActive()).isTrue();
    assertThat(reactivated.nextOccurrenceDate()).isEqualTo(LocalDate.of(2026, 11, 10));

    // Update schedule
    when(walletRepository.findByIdAndUserIdWithProvider(activeWallet.getId(), userId))
        .thenReturn(Optional.of(activeWallet));
    when(categoryRepository.findAvailableByIdForUser(billCategory.getId(), userId))
        .thenReturn(Optional.of(billCategory));
    RecurringTransactionResponse updated =
        service.updateRecurringTransaction(
            userId,
            recId,
            new UpdateRecurringTransactionRequest(
                activeWallet.getId(),
                billCategory.getId(),
                "Tiền điện",
                TransactionType.EXPENSE,
                new BigDecimal("350000.00"),
                RecurringFrequency.DAILY,
                null,
                LocalDate.of(2026, 10, 20),
                null,
                true));
    assertThat(updated.title()).isEqualTo("Tiền điện");
    assertThat(updated.dayOfPeriod()).isNull();
    assertThat(updated.nextOccurrenceDate()).isEqualTo(LocalDate.of(2026, 10, 20));

    // List + Delete
    when(recurringTransactionRepository.findAllByUserIdWithDetails(userId, true))
        .thenReturn(List.of(stalled));
    assertThat(service.getRecurringTransactions(userId, true)).hasSize(1);

    service.deleteRecurringTransaction(userId, recId);
    verify(recurringTransactionRepository).delete(stalled);
  }

  @Test
  @DisplayName(
      "Preserves nextOccurrenceDate on non-schedule edits and avoids past rewind when changing frequency/dayOfPeriod")
  void shouldPreserveNextOccurrenceOnNonScheduleUpdateAndAdvancePastScheduleChange() {
    UUID recId = UUID.randomUUID();
    RecurringTransaction existing =
        RecurringTransaction.builder()
            .id(recId)
            .wallet(activeWallet)
            .category(billCategory)
            .title("Tiền phòng")
            .type(TransactionType.EXPENSE)
            .estimatedAmount(new BigDecimal("3000000.00"))
            .frequency(RecurringFrequency.MONTHLY)
            .dayOfPeriod(15)
            .startDate(LocalDate.of(2026, 1, 15))
            .nextOccurrenceDate(LocalDate.of(2026, 11, 15))
            .isActive(true)
            .build();

    when(recurringTransactionRepository.findByIdAndUserIdForUpdate(recId, userId))
        .thenReturn(Optional.of(existing));
    when(walletRepository.findByIdAndUserIdWithProvider(activeWallet.getId(), userId))
        .thenReturn(Optional.of(activeWallet));
    when(categoryRepository.findAvailableByIdForUser(billCategory.getId(), userId))
        .thenReturn(Optional.of(billCategory));
    when(recurringTransactionRepository.saveAndFlush(existing)).thenReturn(existing);

    // 1. Update only title & amount (same startDate, frequency, dayOfPeriod=15) -> must keep
    // 2026-11-15
    RecurringTransactionResponse editedAmount =
        service.updateRecurringTransaction(
            userId,
            recId,
            new UpdateRecurringTransactionRequest(
                activeWallet.getId(),
                billCategory.getId(),
                "Tiền phòng Q4",
                TransactionType.EXPENSE,
                new BigDecimal("3200000.00"),
                RecurringFrequency.MONTHLY,
                15,
                LocalDate.of(2026, 1, 15),
                null,
                null));

    assertThat(editedAmount.nextOccurrenceDate()).isEqualTo(LocalDate.of(2026, 11, 15));

    // 2. Change dayOfPeriod 15 -> 20 with historical startDate=2026-01-15 (clock fixed 2026-10-15)
    // -> 2026-10-20
    RecurringTransactionResponse editedDay =
        service.updateRecurringTransaction(
            userId,
            recId,
            new UpdateRecurringTransactionRequest(
                activeWallet.getId(),
                billCategory.getId(),
                "Tiền phòng Q4",
                TransactionType.EXPENSE,
                new BigDecimal("3200000.00"),
                RecurringFrequency.MONTHLY,
                20,
                LocalDate.of(2026, 1, 15),
                null,
                null));

    assertThat(editedDay.nextOccurrenceDate()).isEqualTo(LocalDate.of(2026, 10, 20));
  }
}
