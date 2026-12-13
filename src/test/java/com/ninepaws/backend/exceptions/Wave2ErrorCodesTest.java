package com.ninepaws.backend.exceptions;

import static org.assertj.core.api.Assertions.assertThat;

import com.ninepaws.backend.enums.BudgetSortBy;
import com.ninepaws.backend.enums.BudgetStatus;
import com.ninepaws.backend.enums.BudgetTransactionFilter;
import com.ninepaws.backend.enums.PeriodType;
import com.ninepaws.backend.exceptions.error.BudgetErrorCode;
import com.ninepaws.backend.exceptions.error.CategoryErrorCode;
import com.ninepaws.backend.exceptions.error.TransactionErrorCode;
import com.ninepaws.backend.exceptions.error.WalletErrorCode;
import java.util.HashSet;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class Wave2ErrorCodesTest {

  @Test
  @DisplayName("Wave 2 enums define expected constants")
  void shouldDefineWave2Enums() {
    assertThat(PeriodType.values()).containsExactly(PeriodType.MONTHLY, PeriodType.YEARLY);
    assertThat(BudgetStatus.values())
        .containsExactly(BudgetStatus.SAFE, BudgetStatus.WARNING, BudgetStatus.EXCEEDED);
    assertThat(BudgetSortBy.values())
        .containsExactly(
            BudgetSortBy.NAME_ASC, BudgetSortBy.USED_PERCENT_DESC, BudgetSortBy.REMAINING_ASC);
    assertThat(BudgetTransactionFilter.values())
        .containsExactly(BudgetTransactionFilter.ALL, BudgetTransactionFilter.LARGE);
  }

  @Test
  @DisplayName("BudgetErrorCode defines unique codes, messages, and HTTP statuses")
  void shouldDefineBudgetErrorCodes() {
    assertThat(BudgetErrorCode.values()).hasSize(6);

    Set<String> allCodes = new HashSet<>();
    Stream.of(
            WalletErrorCode.values(),
            CategoryErrorCode.values(),
            TransactionErrorCode.values(),
            BudgetErrorCode.values())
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

    assertThat(BudgetErrorCode.BUDGET_NOT_FOUND.getErrorCode()).isEqualTo("BUDGET_501");
    assertThat(BudgetErrorCode.BUDGET_NOT_FOUND.getHttpStatus()).isEqualTo(HttpStatus.NOT_FOUND);

    assertThat(BudgetErrorCode.BUDGET_ALREADY_EXISTS.getErrorCode()).isEqualTo("BUDGET_502");
    assertThat(BudgetErrorCode.BUDGET_ALREADY_EXISTS.getHttpStatus())
        .isEqualTo(HttpStatus.CONFLICT);

    assertThat(BudgetErrorCode.BUDGET_CATEGORY_MUST_BE_EXPENSE.getErrorCode())
        .isEqualTo("BUDGET_503");
    assertThat(BudgetErrorCode.BUDGET_CATEGORY_MUST_BE_EXPENSE.getHttpStatus())
        .isEqualTo(HttpStatus.BAD_REQUEST);

    assertThat(BudgetErrorCode.BUDGET_LIMIT_INVALID.getErrorCode()).isEqualTo("BUDGET_504");
    assertThat(BudgetErrorCode.BUDGET_LIMIT_INVALID.getHttpStatus())
        .isEqualTo(HttpStatus.BAD_REQUEST);

    assertThat(BudgetErrorCode.BUDGET_THRESHOLD_INVALID.getErrorCode()).isEqualTo("BUDGET_505");
    assertThat(BudgetErrorCode.BUDGET_THRESHOLD_INVALID.getHttpStatus())
        .isEqualTo(HttpStatus.BAD_REQUEST);

    assertThat(BudgetErrorCode.BUDGET_INVALID_PERIOD.getErrorCode()).isEqualTo("BUDGET_506");
    assertThat(BudgetErrorCode.BUDGET_INVALID_PERIOD.getHttpStatus())
        .isEqualTo(HttpStatus.BAD_REQUEST);
  }
}
