package com.ninepaws.backend.exceptions;

import static org.assertj.core.api.Assertions.assertThat;

import com.ninepaws.backend.enums.SplitBillParticipantFilter;
import com.ninepaws.backend.exceptions.error.BudgetErrorCode;
import com.ninepaws.backend.exceptions.error.CategoryErrorCode;
import com.ninepaws.backend.exceptions.error.NotificationErrorCode;
import com.ninepaws.backend.exceptions.error.RecurringErrorCode;
import com.ninepaws.backend.exceptions.error.SplitBillErrorCode;
import com.ninepaws.backend.exceptions.error.TransactionErrorCode;
import com.ninepaws.backend.exceptions.error.WalletErrorCode;
import java.util.HashSet;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class Wave3ErrorCodesTest {

  @Test
  @DisplayName("Wave 3 enum defines expected filter constants")
  void shouldDefineWave3Enum() {
    assertThat(SplitBillParticipantFilter.values())
        .containsExactly(
            SplitBillParticipantFilter.ALL,
            SplitBillParticipantFilter.UNPAID,
            SplitBillParticipantFilter.PAID);
  }

  @Test
  @DisplayName("Wave 3 error codes define unique codes, messages, and exact HTTP statuses")
  void shouldDefineWave3ErrorCodes() {
    assertThat(RecurringErrorCode.values()).hasSize(6);
    assertThat(NotificationErrorCode.values()).hasSize(5);
    assertThat(SplitBillErrorCode.values()).hasSize(11);

    Set<String> allCodes = new HashSet<>();
    Stream.of(
            WalletErrorCode.values(),
            CategoryErrorCode.values(),
            TransactionErrorCode.values(),
            BudgetErrorCode.values(),
            RecurringErrorCode.values(),
            NotificationErrorCode.values(),
            SplitBillErrorCode.values())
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

    assertThat(RecurringErrorCode.RECURRING_NOT_FOUND.getErrorCode()).isEqualTo("REC_601");
    assertThat(RecurringErrorCode.RECURRING_NOT_FOUND.getHttpStatus())
        .isEqualTo(HttpStatus.NOT_FOUND);
    assertThat(RecurringErrorCode.RECURRING_IN_PAST_ENDED.getErrorCode()).isEqualTo("REC_606");
    assertThat(RecurringErrorCode.RECURRING_IN_PAST_ENDED.getHttpStatus())
        .isEqualTo(HttpStatus.BAD_REQUEST);

    assertThat(NotificationErrorCode.NOTIFICATION_NOT_FOUND.getErrorCode()).isEqualTo("NOTI_651");
    assertThat(NotificationErrorCode.NOTIFICATION_NOT_FOUND.getHttpStatus())
        .isEqualTo(HttpStatus.NOT_FOUND);
    assertThat(NotificationErrorCode.NOTIFICATION_NOT_ACTIONABLE.getHttpStatus())
        .isEqualTo(HttpStatus.CONFLICT);
    assertThat(NotificationErrorCode.NOTIFICATION_ALREADY_PROCESSED.getHttpStatus())
        .isEqualTo(HttpStatus.CONFLICT);
    assertThat(NotificationErrorCode.RECURRING_TEMPLATE_DELETED.getHttpStatus())
        .isEqualTo(HttpStatus.CONFLICT);
    assertThat(NotificationErrorCode.RECURRING_WALLET_ARCHIVED.getErrorCode())
        .isEqualTo("NOTI_655");
    assertThat(NotificationErrorCode.RECURRING_WALLET_ARCHIVED.getHttpStatus())
        .isEqualTo(HttpStatus.CONFLICT);

    assertThat(SplitBillErrorCode.SPLIT_BILL_NOT_FOUND.getErrorCode()).isEqualTo("SPLIT_701");
    assertThat(SplitBillErrorCode.SPLIT_BILL_NOT_FOUND.getHttpStatus())
        .isEqualTo(HttpStatus.NOT_FOUND);
    assertThat(SplitBillErrorCode.SPLIT_PARTICIPANT_NOT_FOUND.getErrorCode())
        .isEqualTo("SPLIT_702");
    assertThat(SplitBillErrorCode.SPLIT_PARTICIPANT_NOT_FOUND.getHttpStatus())
        .isEqualTo(HttpStatus.NOT_FOUND);
    assertThat(SplitBillErrorCode.SPLIT_HOST_PAYMENT_IMMUTABLE.getHttpStatus())
        .isEqualTo(HttpStatus.CONFLICT);
    assertThat(SplitBillErrorCode.SPLIT_BILL_HAS_SETTLED_PAYMENTS.getErrorCode())
        .isEqualTo("SPLIT_707");
    assertThat(SplitBillErrorCode.SPLIT_BILL_HAS_SETTLED_PAYMENTS.getHttpStatus())
        .isEqualTo(HttpStatus.CONFLICT);
    assertThat(SplitBillErrorCode.SPLIT_AMOUNT_INVALID.getErrorCode()).isEqualTo("SPLIT_710");
    assertThat(SplitBillErrorCode.SPLIT_AMOUNT_INVALID.getHttpStatus())
        .isEqualTo(HttpStatus.BAD_REQUEST);
    assertThat(SplitBillErrorCode.SPLIT_PARTICIPANT_ALREADY_PAID.getErrorCode())
        .isEqualTo("SPLIT_711");
    assertThat(SplitBillErrorCode.SPLIT_PARTICIPANT_ALREADY_PAID.getHttpStatus())
        .isEqualTo(HttpStatus.CONFLICT);
  }
}
