package com.ninepaws.backend.exceptions;

import static org.assertj.core.api.Assertions.assertThat;

import com.ninepaws.backend.constants.RedisKeyConstants;
import com.ninepaws.backend.exceptions.error.AuthErrorCode;
import com.ninepaws.backend.exceptions.error.BudgetErrorCode;
import com.ninepaws.backend.exceptions.error.CategoryErrorCode;
import com.ninepaws.backend.exceptions.error.ChatErrorCode;
import com.ninepaws.backend.exceptions.error.NotificationErrorCode;
import com.ninepaws.backend.exceptions.error.RecurringErrorCode;
import com.ninepaws.backend.exceptions.error.SplitBillErrorCode;
import com.ninepaws.backend.exceptions.error.StorageErrorCode;
import com.ninepaws.backend.exceptions.error.SystemErrorCode;
import com.ninepaws.backend.exceptions.error.TransactionErrorCode;
import com.ninepaws.backend.exceptions.error.UserErrorCode;
import com.ninepaws.backend.exceptions.error.WalletErrorCode;
import com.ninepaws.backend.exceptions.error.WebErrorCode;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class Wave4ErrorCodesTest {

  @Test
  @DisplayName(
      "Wave 4 ChatErrorCode and StorageErrorCode define unique codes and exact HTTP statuses")
  void shouldDefineUniqueWave4ErrorCodesAndHttpStatuses() {
    assertThat(ChatErrorCode.values()).hasSize(6);
    assertThat(StorageErrorCode.values()).hasSize(4);

    Set<String> allCodes = new HashSet<>();
    Stream.of(
            AuthErrorCode.values(),
            UserErrorCode.values(),
            WalletErrorCode.values(),
            CategoryErrorCode.values(),
            TransactionErrorCode.values(),
            BudgetErrorCode.values(),
            RecurringErrorCode.values(),
            NotificationErrorCode.values(),
            SplitBillErrorCode.values(),
            ChatErrorCode.values(),
            StorageErrorCode.values(),
            WebErrorCode.values(),
            SystemErrorCode.values())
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

    assertThat(ChatErrorCode.CHAT_MESSAGE_NOT_FOUND.getErrorCode()).isEqualTo("CHAT_801");
    assertThat(ChatErrorCode.CHAT_MESSAGE_NOT_FOUND.getHttpStatus())
        .isEqualTo(HttpStatus.NOT_FOUND);
    assertThat(ChatErrorCode.CHAT_DRAFT_NOT_AVAILABLE.getErrorCode()).isEqualTo("CHAT_802");
    assertThat(ChatErrorCode.CHAT_DRAFT_NOT_AVAILABLE.getHttpStatus())
        .isEqualTo(HttpStatus.CONFLICT);
    assertThat(ChatErrorCode.CHAT_DRAFT_ALREADY_CONFIRMED.getErrorCode()).isEqualTo("CHAT_803");
    assertThat(ChatErrorCode.CHAT_DRAFT_ALREADY_CONFIRMED.getHttpStatus())
        .isEqualTo(HttpStatus.CONFLICT);
    assertThat(ChatErrorCode.CHAT_DRAFT_INVALID.getErrorCode()).isEqualTo("CHAT_804");
    assertThat(ChatErrorCode.CHAT_DRAFT_INVALID.getHttpStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
    assertThat(ChatErrorCode.AI_SERVICE_UNAVAILABLE.getErrorCode()).isEqualTo("CHAT_805");
    assertThat(ChatErrorCode.AI_SERVICE_UNAVAILABLE.getHttpStatus())
        .isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
    assertThat(ChatErrorCode.CHAT_RATE_LIMIT_EXCEEDED.getErrorCode()).isEqualTo("CHAT_806");
    assertThat(ChatErrorCode.CHAT_RATE_LIMIT_EXCEEDED.getHttpStatus())
        .isEqualTo(HttpStatus.TOO_MANY_REQUESTS);

    assertThat(StorageErrorCode.FILE_EMPTY.getErrorCode()).isEqualTo("FILE_901");
    assertThat(StorageErrorCode.FILE_EMPTY.getHttpStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
    assertThat(StorageErrorCode.FILE_TYPE_NOT_ALLOWED.getErrorCode()).isEqualTo("FILE_902");
    assertThat(StorageErrorCode.FILE_TYPE_NOT_ALLOWED.getHttpStatus())
        .isEqualTo(HttpStatus.BAD_REQUEST);
    assertThat(StorageErrorCode.FILE_TOO_LARGE.getErrorCode()).isEqualTo("FILE_903");
    assertThat(StorageErrorCode.FILE_TOO_LARGE.getHttpStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
    assertThat(StorageErrorCode.FILE_STORAGE_UNAVAILABLE.getErrorCode()).isEqualTo("FILE_904");
    assertThat(StorageErrorCode.FILE_STORAGE_UNAVAILABLE.getHttpStatus())
        .isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);

    UUID userId = UUID.randomUUID();
    assertThat(RedisKeyConstants.chatRateLimitKey(userId)).isEqualTo("9paws:rate:chat:" + userId);
  }
}
