package com.ninepaws.backend.configs;

import java.net.URI;
import java.time.Duration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Condition;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.context.annotation.Conditional;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.type.AnnotatedTypeMetadata;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.checksums.RequestChecksumCalculation;
import software.amazon.awssdk.core.checksums.ResponseChecksumValidation;
import software.amazon.awssdk.http.apache5.Apache5HttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;

@Configuration
@EnableConfigurationProperties(S3StorageProperties.class)
public class S3StorageConfig {

  @Bean(destroyMethod = "close")
  @Conditional(S3ConfiguredCondition.class)
  public S3Client s3Client(S3StorageProperties properties) {
    String regionValue =
        (properties.region() == null || properties.region().isBlank())
            ? "us-east-1"
            : properties.region().trim();
    return S3Client.builder()
        .endpointOverride(URI.create(properties.endpoint().trim()))
        .region(Region.of(regionValue))
        .credentialsProvider(
            StaticCredentialsProvider.create(
                AwsBasicCredentials.create(
                    properties.accessKey().trim(), properties.secretKey().trim())))
        .httpClientBuilder(
            Apache5HttpClient.builder()
                .connectionTimeout(Duration.ofSeconds(5))
                .socketTimeout(Duration.ofSeconds(20))
                .connectionAcquisitionTimeout(Duration.ofSeconds(5))
                .connectionMaxIdleTime(Duration.ofSeconds(30))
                .maxConnections(50)
                .expectContinueEnabled(false)
                .tcpKeepAlive(true))
        .serviceConfiguration(buildS3Configuration(properties))
        .requestChecksumCalculation(RequestChecksumCalculation.WHEN_REQUIRED)
        .responseChecksumValidation(ResponseChecksumValidation.WHEN_REQUIRED)
        .overrideConfiguration(
            override ->
                override
                    .apiCallTimeout(Duration.ofSeconds(30))
                    .apiCallAttemptTimeout(Duration.ofSeconds(20)))
        .build();
  }

  S3Configuration buildS3Configuration(S3StorageProperties properties) {
    return S3Configuration.builder()
        .pathStyleAccessEnabled(properties.pathStyleAccess())
        .chunkedEncodingEnabled(false)
        .expectContinueEnabled(false)
        .build();
  }

  static class S3ConfiguredCondition implements Condition {

    @Override
    public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
      Environment env = context.getEnvironment();
      return hasText(env.getProperty("app.s3.endpoint"))
          && hasText(env.getProperty("app.s3.bucket"))
          && hasText(env.getProperty("app.s3.access-key"))
          && hasText(env.getProperty("app.s3.secret-key"));
    }

    private boolean hasText(String value) {
      return value != null && !value.isBlank();
    }
  }
}
