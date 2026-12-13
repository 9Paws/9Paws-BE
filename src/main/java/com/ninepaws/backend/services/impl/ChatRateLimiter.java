package com.ninepaws.backend.services.impl;

import com.ninepaws.backend.configs.AiChatProperties;
import com.ninepaws.backend.constants.RedisKeyConstants;
import com.ninepaws.backend.exceptions.BaseAppException;
import com.ninepaws.backend.exceptions.error.ChatErrorCode;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class ChatRateLimiter {

  private static final Duration WINDOW_DURATION = Duration.ofSeconds(60);

  private final StringRedisTemplate stringRedisTemplate;
  private final AiChatProperties aiChatProperties;

  public void enforceWithinLimit(UUID userId) {
    int limit = Math.max(1, aiChatProperties.getRateLimitPerMinute());
    String key = RedisKeyConstants.chatRateLimitKey(userId);
    Long count = stringRedisTemplate.opsForValue().increment(key);
    if (count == null) {
      return;
    }
    if (count == 1L) {
      stringRedisTemplate.expire(key, WINDOW_DURATION);
    } else {
      Long ttlSeconds = stringRedisTemplate.getExpire(key, TimeUnit.SECONDS);
      if (ttlSeconds != null && ttlSeconds == -1L) {
        stringRedisTemplate.expire(key, WINDOW_DURATION);
      }
    }
    if (count > limit) {
      throw new BaseAppException(ChatErrorCode.CHAT_RATE_LIMIT_EXCEEDED);
    }
  }
}
