package com.ninepaws.backend.exceptions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ninepaws.backend.events.TransactionChangedEvent;
import com.ninepaws.backend.exceptions.error.CategoryErrorCode;
import com.ninepaws.backend.exceptions.error.TransactionErrorCode;
import com.ninepaws.backend.exceptions.error.WalletErrorCode;
import java.time.YearMonth;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class Wave1ErrorCodesTest {

  @Test
  @DisplayName("Wave 1 error codes have unique codes, messages, and expected HTTP statuses")
  void shouldDefineExpectedErrorCodesAndStatuses() {
    assertThat(WalletErrorCode.values()).hasSize(8);
    assertThat(CategoryErrorCode.values()).hasSize(5);
    assertThat(TransactionErrorCode.values()).hasSize(4);

    Set<String> allCodes = new HashSet<>();
    Stream.of(WalletErrorCode.values(), CategoryErrorCode.values(), TransactionErrorCode.values())
        .flatMap(Stream::of)
        .forEach(
            code -> {
              assertThat(code.getErrorCode()).isNotBlank();
              assertThat(code.getMessage()).isNotBlank();
              assertThat(code.getHttpStatus()).isNotNull();
              assertThat(allCodes.add(code.getErrorCode()))
                  .as("Duplicate errorCode: %s", code.getErrorCode())
                  .isTrue();
            });

    assertThat(WalletErrorCode.PROVIDER_NOT_FOUND.getHttpStatus()).isEqualTo(HttpStatus.NOT_FOUND);
    assertThat(WalletErrorCode.WALLET_NOT_FOUND.getHttpStatus()).isEqualTo(HttpStatus.NOT_FOUND);
    assertThat(WalletErrorCode.WALLET_ARCHIVED.getHttpStatus()).isEqualTo(HttpStatus.CONFLICT);
    assertThat(WalletErrorCode.WALLET_HAS_ACTIVE_SPLIT_BILL.getHttpStatus())
        .isEqualTo(HttpStatus.CONFLICT);

    assertThat(CategoryErrorCode.SYSTEM_CATEGORY_READ_ONLY.getHttpStatus())
        .isEqualTo(HttpStatus.FORBIDDEN);
    assertThat(CategoryErrorCode.CATEGORY_DUPLICATE.getHttpStatus()).isEqualTo(HttpStatus.CONFLICT);
    assertThat(CategoryErrorCode.CATEGORY_IN_USE.getHttpStatus()).isEqualTo(HttpStatus.CONFLICT);
    assertThat(CategoryErrorCode.CATEGORY_TYPE_MISMATCH.getHttpStatus())
        .isEqualTo(HttpStatus.BAD_REQUEST);

    assertThat(TransactionErrorCode.TRANSACTION_NOT_FOUND.getHttpStatus())
        .isEqualTo(HttpStatus.NOT_FOUND);
    assertThat(TransactionErrorCode.SPLIT_BILL_SETTLEMENT_IMMUTABLE.getHttpStatus())
        .isEqualTo(HttpStatus.CONFLICT);
    assertThat(TransactionErrorCode.INVALID_PERIOD.getHttpStatus())
        .isEqualTo(HttpStatus.BAD_REQUEST);
  }

  @Test
  @DisplayName("TransactionChangedEvent defensively copies category and yearMonth sets")
  void shouldDefensivelyCopySetsInTransactionChangedEvent() {
    UUID userId = UUID.randomUUID();
    UUID categoryId = UUID.randomUUID();
    Set<UUID> mutableCategories = new HashSet<>(Set.of(categoryId));
    Set<YearMonth> mutableMonths = new HashSet<>(Set.of(YearMonth.of(2026, 10)));

    TransactionChangedEvent event =
        new TransactionChangedEvent(userId, mutableCategories, mutableMonths);

    mutableCategories.add(UUID.randomUUID());
    mutableMonths.add(YearMonth.of(2026, 11));

    assertThat(event.userId()).isEqualTo(userId);
    assertThat(event.affectedCategoryIds()).containsExactly(categoryId);
    assertThat(event.affectedYearMonths()).containsExactly(YearMonth.of(2026, 10));
    assertThatThrownBy(() -> event.affectedCategoryIds().add(UUID.randomUUID()))
        .isInstanceOf(UnsupportedOperationException.class);
    assertThatThrownBy(() -> event.affectedYearMonths().add(YearMonth.of(2026, 12)))
        .isInstanceOf(UnsupportedOperationException.class);

    TransactionChangedEvent emptyEvent = new TransactionChangedEvent(userId, null, null);
    assertThat(emptyEvent.affectedCategoryIds()).isEmpty();
    assertThat(emptyEvent.affectedYearMonths()).isEmpty();
  }
}
