package com.ninepaws.backend.configs;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.time.Duration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import software.amazon.awssdk.core.checksums.RequestChecksumCalculation;
import software.amazon.awssdk.core.checksums.ResponseChecksumValidation;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.S3ServiceClientConfiguration;

class S3StorageConfigTest {

  private final S3StorageConfig config = new S3StorageConfig();

  @Test
  @DisplayName(
      "buildS3Configuration disables chunked encoding and expect-continue while preserving path-style setting")
  void shouldBuildS3ConfigurationWithChunkedAndExpectContinueDisabled() {
    S3Configuration pathStyleConfig = config.buildS3Configuration(properties("us-east-1", true));
    assertThat(pathStyleConfig.chunkedEncodingEnabled()).isFalse();
    assertThat(pathStyleConfig.expectContinueEnabled()).isFalse();
    assertThat(pathStyleConfig.pathStyleAccessEnabled()).isTrue();

    S3Configuration virtualHostConfig = config.buildS3Configuration(properties("us-east-1", false));
    assertThat(virtualHostConfig.chunkedEncodingEnabled()).isFalse();
    assertThat(virtualHostConfig.expectContinueEnabled()).isFalse();
    assertThat(virtualHostConfig.pathStyleAccessEnabled()).isFalse();
  }

  @Test
  @DisplayName(
      "s3Client configures endpoint, WHEN_REQUIRED checksums, timeouts, and blank region fallback")
  void shouldBuildS3ClientWithHardenedSettingsAndBlankRegionFallback() {
    try (S3Client client = config.s3Client(properties("  us-east-1  ", true))) {
      S3ServiceClientConfiguration serviceConfig = client.serviceClientConfiguration();
      assertThat(serviceConfig.endpointOverride())
          .contains(URI.create("https://ninepaws.dpdns.org:8443"));
      assertThat(serviceConfig.region()).isEqualTo(Region.US_EAST_1);
      assertThat(serviceConfig.requestChecksumCalculation())
          .isEqualTo(RequestChecksumCalculation.WHEN_REQUIRED);
      assertThat(serviceConfig.responseChecksumValidation())
          .isEqualTo(ResponseChecksumValidation.WHEN_REQUIRED);
      assertThat(serviceConfig.overrideConfiguration().apiCallTimeout())
          .contains(Duration.ofSeconds(30));
      assertThat(serviceConfig.overrideConfiguration().apiCallAttemptTimeout())
          .contains(Duration.ofSeconds(20));
    }

    try (S3Client fallbackClient = config.s3Client(properties("   ", true))) {
      assertThat(fallbackClient.serviceClientConfiguration().region()).isEqualTo(Region.US_EAST_1);
    }
  }

  private S3StorageProperties properties(String region, boolean pathStyleAccess) {
    return new S3StorageProperties(
        "  https://ninepaws.dpdns.org:8443  ",
        "https://ninepaws.dpdns.org:8443",
        region,
        "ninepaws-images",
        "  access-key  ",
        "  secret-key  ",
        pathStyleAccess);
  }
}
