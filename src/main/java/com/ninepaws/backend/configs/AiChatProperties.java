package com.ninepaws.backend.configs;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Getter
@Setter
@ConfigurationProperties(prefix = "app.ai")
public class AiChatProperties {

  private int historyLimit = 10;
  private int rateLimitPerMinute = 20;
}
