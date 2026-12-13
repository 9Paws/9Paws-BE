package com.ninepaws.backend.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ninepaws.backend.dtos.transaction.CreateTransactionRequest;
import com.ninepaws.backend.dtos.transaction.MonthlyTransactionHistoryResponse;
import com.ninepaws.backend.entities.Category;
import com.ninepaws.backend.entities.Transaction;
import com.ninepaws.backend.entities.User;
import com.ninepaws.backend.entities.Wallet;
import com.ninepaws.backend.enums.TransactionSource;
import com.ninepaws.backend.enums.TransactionType;
import com.ninepaws.backend.enums.WalletType;
import com.ninepaws.backend.exceptions.BaseAppException;
import com.ninepaws.backend.exceptions.error.TransactionErrorCode;
import com.ninepaws.backend.repositories.TransactionRepository;
import com.ninepaws.backend.services.impl.TransactionServiceImpl;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class TransactionServiceTest {

  @Mock private TransactionLedgerService ledgerService;
  @Mock private TransactionRepository transactionRepository;

  @InjectMocks private TransactionServiceImpl transactionService;

  private final UUID userId = UUID.randomUUID();

  @Test
  @DisplayName("createManualTransaction always delegates with TransactionSource.MANUAL")
  void shouldForceManualSource() {
    UUID walletId = UUID.randomUUID();
    UUID catId = UUID.randomUUID();
    Instant now = Instant.parse("2026-10-05T05:00:00Z");
    Wallet wallet = Wallet.builder().id(walletId).name("VCB").type(WalletType.BANK).build();
    Category cat =
        Category.builder()
            .id(catId)
            .name("Ẩm thực")
            .type(TransactionType.EXPENSE)
            .iconUrl("Utensils")
            .colorCode("#FF6B35")
            .build();
    Transaction tx =
        Transaction.builder()
            .id(UUID.randomUUID())
            .wallet(wallet)
            .category(cat)
            .type(TransactionType.EXPENSE)
            .amount(new BigDecimal("65000.00"))
            .note("Phở")
            .transactionDate(now)
            .source(TransactionSource.MANUAL)
            .build();

    when(ledgerService.recordTransaction(
            userId,
            walletId,
            catId,
            TransactionType.EXPENSE,
            new BigDecimal("65000.00"),
            "Phở",
            now,
            TransactionSource.MANUAL))
        .thenReturn(tx);

    var response =
        transactionService.createManualTransaction(
            userId,
            new CreateTransactionRequest(
                walletId, catId, TransactionType.EXPENSE, new BigDecimal("65000.00"), "Phở", now));

    assertThat(response.source()).isEqualTo(TransactionSource.MANUAL);
    assertThat(response.wallet().name()).isEqualTo("VCB");
    assertThat(response.category().name()).isEqualTo("Ẩm thực");
  }

  @Test
  @DisplayName(
      "getMonthlyHistory groups by Asia/Ho_Chi_Minh date including UTC+7 midnight boundary")
  void shouldGroupMonthlyHistoryByVietnamDateAndComputeTotals() {
    User user = User.builder().id(userId).build();
    Wallet wallet =
        Wallet.builder().id(UUID.randomUUID()).user(user).name("VCB").type(WalletType.BANK).build();
    Category food =
        Category.builder()
            .id(UUID.randomUUID())
            .name("Ẩm thực")
            .type(TransactionType.EXPENSE)
            .iconUrl("Utensils")
            .colorCode("#FF6B35")
            .build();
    Category debt =
        Category.builder()
            .id(UUID.randomUUID())
            .name("Thu nợ bill")
            .type(TransactionType.INCOME)
            .iconUrl("Users")
            .colorCode("#0EA5E9")
            .build();

    // Oct 5 16:05 UTC+7 -> 09:05Z
    Transaction tx1 =
        Transaction.builder()
            .id(UUID.randomUUID())
            .wallet(wallet)
            .category(debt)
            .type(TransactionType.INCOME)
            .amount(new BigDecimal("370000.00"))
            .note("Lẩu Haidilao (Nam)")
            .transactionDate(Instant.parse("2026-10-05T09:05:00Z"))
            .source(TransactionSource.SPLIT_BILL)
            .build();
    // Oct 5 08:15 UTC+7 -> 01:15Z
    Transaction tx2 =
        Transaction.builder()
            .id(UUID.randomUUID())
            .wallet(wallet)
            .category(food)
            .type(TransactionType.EXPENSE)
            .amount(new BigDecimal("65000.00"))
            .note("Phở bò")
            .transactionDate(Instant.parse("2026-10-05T01:15:00Z"))
            .source(TransactionSource.MANUAL)
            .build();
    // Oct 1 00:30 UTC+7 -> Sep 30 17:30Z (must group under 2026-10-01!)
    Transaction txBoundary =
        Transaction.builder()
            .id(UUID.randomUUID())
            .wallet(wallet)
            .category(food)
            .type(TransactionType.EXPENSE)
            .amount(new BigDecimal("120000.00"))
            .note("Ăn khuya đầu tháng")
            .transactionDate(Instant.parse("2026-09-30T17:30:00Z"))
            .source(TransactionSource.MANUAL)
            .build();

    when(transactionRepository.findMonthlyHistory(
            eq(userId),
            eq(Instant.parse("2026-09-30T17:00:00Z")),
            eq(Instant.parse("2026-10-31T17:00:00Z")),
            eq(null),
            eq(null),
            eq(null),
            eq(null)))
        .thenReturn(List.of(tx1, tx2, txBoundary));

    MonthlyTransactionHistoryResponse history =
        transactionService.getMonthlyHistory(userId, 10, 2026, null, null, null, "  ");

    verify(transactionRepository)
        .findMonthlyHistory(
            userId,
            Instant.parse("2026-09-30T17:00:00Z"),
            Instant.parse("2026-10-31T17:00:00Z"),
            null,
            null,
            null,
            null);
    assertThat(history.month()).isEqualTo(10);
    assertThat(history.year()).isEqualTo(2026);
    assertThat(history.totalCount()).isEqualTo(3);
    assertThat(history.totalExpense()).isEqualByComparingTo("185000.00");
    assertThat(history.totalIncome()).isEqualByComparingTo("370000.00");
    assertThat(history.dailyGroups()).hasSize(2);
    assertThat(history.dailyGroups().get(0).date()).isEqualTo(LocalDate.of(2026, 10, 5));
    assertThat(history.dailyGroups().get(0).totalExpense()).isEqualByComparingTo("65000.00");
    assertThat(history.dailyGroups().get(0).totalIncome()).isEqualByComparingTo("370000.00");
    assertThat(history.dailyGroups().get(1).date()).isEqualTo(LocalDate.of(2026, 10, 1));
    assertThat(history.dailyGroups().get(1).totalExpense()).isEqualByComparingTo("120000.00");
  }

  @Test
  @DisplayName("getMonthlyHistory rejects invalid month or year with 400 TX_404")
  void shouldRejectInvalidPeriod() {
    assertThatThrownBy(
            () -> transactionService.getMonthlyHistory(userId, 13, 2026, null, null, null, null))
        .isInstanceOf(BaseAppException.class)
        .extracting("errorCode")
        .isEqualTo(TransactionErrorCode.INVALID_PERIOD);
  }

  @Test
  @DisplayName(
      "getMonthlyHistory escapes LIKE wildcards in keyword and returns scale-2 0.00 totals when empty")
  void shouldEscapeWildcardsAndReturnScale2ZeroWhenEmpty() {
    when(transactionRepository.findMonthlyHistory(
            eq(userId), any(), any(), eq(null), eq(null), eq(null), eq("50\\%\\_off")))
        .thenReturn(List.of());

    MonthlyTransactionHistoryResponse empty =
        transactionService.getMonthlyHistory(userId, 10, 2026, null, null, null, " 50%_off ");

    verify(transactionRepository)
        .findMonthlyHistory(
            eq(userId), any(), any(), eq(null), eq(null), eq(null), eq("50\\%\\_off"));
    assertThat(empty.totalExpense()).isEqualTo(new BigDecimal("0.00"));
    assertThat(empty.totalIncome()).isEqualTo(new BigDecimal("0.00"));
  }
}
