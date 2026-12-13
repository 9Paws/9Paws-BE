package com.ninepaws.backend.configs;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.s3")
public record S3StorageProperties(
    String endpoint,
    String publicUrl,
    String region,
    String bucket,
    String accessKey,
    String secretKey,
    boolean pathStyleAccess) {

  public String effectivePublicBaseUrl() {
    String raw =
        (publicUrl != null && !publicUrl.isBlank())
            ? publicUrl
            : (endpoint != null ? endpoint : "");
    String trimmed = raw.trim();
    while (trimmed.endsWith("/")) {
      trimmed = trimmed.substring(0, trimmed.length() - 1);
    }
    return trimmed;
  }
}
