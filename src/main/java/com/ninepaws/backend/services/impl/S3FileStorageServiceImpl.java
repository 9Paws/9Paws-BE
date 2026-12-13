package com.ninepaws.backend.services.impl;

import com.ninepaws.backend.configs.S3StorageProperties;
import com.ninepaws.backend.exceptions.BaseAppException;
import com.ninepaws.backend.exceptions.error.StorageErrorCode;
import com.ninepaws.backend.services.FileStorageService;
import com.ninepaws.backend.services.impl.ImageMagicBytesValidator.ValidatedImage;
import java.net.URI;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

@Slf4j
@Service
@RequiredArgsConstructor
public class S3FileStorageServiceImpl implements FileStorageService {

  private static final String AVATARS_PREFIX = "avatars/";
  private static final String CACHE_CONTROL_IMMUTABLE = "public, max-age=31536000, immutable";

  private final ObjectProvider<S3Client> s3ClientProvider;
  private final S3StorageProperties s3Properties;
  private final ImageMagicBytesValidator imageMagicBytesValidator;

  @Override
  public String uploadAvatar(UUID userId, MultipartFile file) {
    ValidatedImage validated = imageMagicBytesValidator.validateAndDetect(file);
    S3Client s3Client = requireConfiguredClient();
    String bucket = s3Properties.bucket().trim();
    String key = AVATARS_PREFIX + userId + "/" + UUID.randomUUID() + "." + validated.extension();

    try {
      PutObjectRequest putRequest =
          PutObjectRequest.builder()
              .bucket(bucket)
              .key(key)
              .contentType(validated.contentType())
              .contentLength((long) validated.bytes().length)
              .cacheControl(CACHE_CONTROL_IMMUTABLE)
              .build();
      s3Client.putObject(putRequest, RequestBody.fromBytes(validated.bytes()));
      return buildPublicUrl(bucket, key);
    } catch (SdkException ex) {
      log.error("Failed to upload avatar to MinIO/S3 key={}", key, ex);
      throw new BaseAppException(StorageErrorCode.FILE_STORAGE_UNAVAILABLE);
    }
  }

  @Override
  public void deleteAvatarIfManaged(String avatarUrl, boolean throwOnError) {
    String key = extractManagedKey(avatarUrl);
    if (key == null) {
      return;
    }

    S3Client s3Client = s3ClientProvider.getIfAvailable();
    if (s3Client == null || s3Properties.bucket() == null || s3Properties.bucket().isBlank()) {
      if (throwOnError) {
        throw new BaseAppException(StorageErrorCode.FILE_STORAGE_UNAVAILABLE);
      }
      log.warn("Skipping best-effort avatar delete because S3Client is not configured");
      return;
    }

    String bucket = s3Properties.bucket().trim();
    try {
      s3Client.deleteObject(DeleteObjectRequest.builder().bucket(bucket).key(key).build());
    } catch (SdkException ex) {
      if (throwOnError) {
        throw new BaseAppException(StorageErrorCode.FILE_STORAGE_UNAVAILABLE);
      }
      log.warn("Best-effort S3 avatar deletion failed for key={}: {}", key, ex.getMessage());
    }
  }

  private S3Client requireConfiguredClient() {
    S3Client client = s3ClientProvider.getIfAvailable();
    if (client == null
        || s3Properties.bucket() == null
        || s3Properties.bucket().isBlank()
        || s3Properties.effectivePublicBaseUrl().isBlank()) {
      throw new BaseAppException(StorageErrorCode.FILE_STORAGE_UNAVAILABLE);
    }
    return client;
  }

  private String buildPublicUrl(String bucket, String key) {
    String baseUrl = s3Properties.effectivePublicBaseUrl();
    if (s3Properties.pathStyleAccess()) {
      return baseUrl + "/" + bucket + "/" + key;
    }
    URI baseUri = URI.create(baseUrl);
    String portPart = baseUri.getPort() != -1 ? ":" + baseUri.getPort() : "";
    return baseUri.getScheme() + "://" + bucket + "." + baseUri.getHost() + portPart + "/" + key;
  }

  private String extractManagedKey(String avatarUrl) {
    if (avatarUrl == null || avatarUrl.isBlank() || s3Properties.bucket() == null) {
      return null;
    }
    String baseUrl = s3Properties.effectivePublicBaseUrl();
    if (baseUrl.isBlank()) {
      return null;
    }
    String bucket = s3Properties.bucket().trim();
    String pathPrefix = baseUrl + "/" + bucket + "/" + AVATARS_PREFIX;
    if (avatarUrl.startsWith(pathPrefix)) {
      return AVATARS_PREFIX + avatarUrl.substring(pathPrefix.length());
    }
    URI baseUri = URI.create(baseUrl);
    String portPart = baseUri.getPort() != -1 ? ":" + baseUri.getPort() : "";
    String hostPrefix =
        baseUri.getScheme()
            + "://"
            + bucket
            + "."
            + baseUri.getHost()
            + portPart
            + "/"
            + AVATARS_PREFIX;
    if (avatarUrl.startsWith(hostPrefix)) {
      return AVATARS_PREFIX + avatarUrl.substring(hostPrefix.length());
    }
    return null;
  }
}
