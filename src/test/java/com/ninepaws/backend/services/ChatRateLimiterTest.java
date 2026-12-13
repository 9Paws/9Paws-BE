package com.ninepaws.backend.services;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ninepaws.backend.configs.AiChatProperties;
import com.ninepaws.backend.constants.RedisKeyConstants;
import com.ninepaws.backend.exceptions.BaseAppException;
import com.ninepaws.backend.exceptions.error.ChatErrorCode;
import com.ninepaws.backend.services.impl.ChatRateLimiter;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

@ExtendWith(MockitoExtension.class)
class ChatRateLimiterTest {

  @Mock private StringRedisTemplate stringRedisTemplate;
  @Mock private ValueOperations<String, String> valueOperations;

  private AiChatProperties properties;
  private ChatRateLimiter rateLimiter;
  private UUID userId;
  private String expectedKey;

  @BeforeEach
  void setUp() {
    properties = new AiChatProperties();
    properties.setRateLimitPerMinute(15);
    rateLimiter = new ChatRateLimiter(stringRedisTemplate, properties);
    userId = UUID.randomUUID();
    expectedKey = RedisKeyConstants.chatRateLimitKey(userId);
    when(stringRedisTemplate.opsForValue()).thenReturn(valueOperations);
  }

  @Test
  @DisplayName("Sets 60s expiry on first request in fixed window")
  void shouldSetExpiryOnFirstIncrement() {
    when(valueOperations.increment(expectedKey)).thenReturn(1L);

    assertThatCode(() -> rateLimiter.enforceWithinLimit(userId)).doesNotThrowAnyException();

    verify(stringRedisTemplate).expire(expectedKey, Duration.ofSeconds(60));
  }

  @Test
  @DisplayName("Self-heals missing TTL when Redis key has -1 expire")
  void shouldSelfHealMissingTtl() {
    when(valueOperations.increment(expectedKey)).thenReturn(3L);
    when(stringRedisTemplate.getExpire(expectedKey, TimeUnit.SECONDS)).thenReturn(-1L);

    assertThatCode(() -> rateLimiter.enforceWithinLimit(userId)).doesNotThrowAnyException();

    verify(stringRedisTemplate).expire(expectedKey, Duration.ofSeconds(60));
  }

  @Test
  @DisplayName("Allows up to limit and throws 429 CHAT_806 when rate limit is exceeded")
  void shouldThrowRateLimitExceededOverLimit() {
    when(valueOperations.increment(expectedKey)).thenReturn(15L);
    when(stringRedisTemplate.getExpire(expectedKey, TimeUnit.SECONDS)).thenReturn(42L);
    assertThatCode(() -> rateLimiter.enforceWithinLimit(userId)).doesNotThrowAnyException();
    verify(stringRedisTemplate, never()).expire(eq(expectedKey), any(Duration.class));

    when(valueOperations.increment(expectedKey)).thenReturn(16L);
    when(stringRedisTemplate.getExpire(expectedKey, TimeUnit.SECONDS)).thenReturn(42L);
    assertThatThrownBy(() -> rateLimiter.enforceWithinLimit(userId))
        .isInstanceOf(BaseAppException.class)
        .satisfies(
            ex ->
                assertThatCode(
                        () -> {
                          if (((BaseAppException) ex).getErrorCode()
                              != ChatErrorCode.CHAT_RATE_LIMIT_EXCEEDED) {
                            throw new AssertionError("Wrong error code");
                          }
                        })
                    .doesNotThrowAnyException());
    verify(stringRedisTemplate, never()).expire(eq(expectedKey), any(Duration.class));
  }

  @Test
  @DisplayName(
      "Self-heals missing TTL (-1) even when count exceeds rate limit so users are never locked out")
  void shouldSelfHealMissingTtlEvenOverLimit() {
    when(valueOperations.increment(expectedKey)).thenReturn(16L);
    when(stringRedisTemplate.getExpire(expectedKey, TimeUnit.SECONDS)).thenReturn(-1L);

    assertThatThrownBy(() -> rateLimiter.enforceWithinLimit(userId))
        .isInstanceOf(BaseAppException.class)
        .satisfies(
            ex ->
                assertThatCode(
                        () -> {
                          if (((BaseAppException) ex).getErrorCode()
                              != ChatErrorCode.CHAT_RATE_LIMIT_EXCEEDED) {
                            throw new AssertionError("Wrong error code");
                          }
                        })
                    .doesNotThrowAnyException());

    verify(stringRedisTemplate).expire(expectedKey, Duration.ofSeconds(60));
  }
}
