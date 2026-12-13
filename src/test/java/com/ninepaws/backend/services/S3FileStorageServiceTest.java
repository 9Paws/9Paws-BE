package com.ninepaws.backend.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ninepaws.backend.configs.S3StorageProperties;
import com.ninepaws.backend.exceptions.BaseAppException;
import com.ninepaws.backend.exceptions.error.StorageErrorCode;
import com.ninepaws.backend.services.impl.ImageMagicBytesValidator;
import com.ninepaws.backend.services.impl.S3FileStorageServiceImpl;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mock.web.MockMultipartFile;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectResponse;

class S3FileStorageServiceTest {

  private S3Client s3Client;
  private ObjectProvider<S3Client> s3ClientProvider;
  private S3StorageProperties properties;
  private S3FileStorageServiceImpl service;

  @BeforeEach
  @SuppressWarnings("unchecked")
  void setUp() {
    s3Client = mock(S3Client.class);
    s3ClientProvider = mock(ObjectProvider.class);
    properties =
        new S3StorageProperties(
            "https://ninepaws.dpdns.org:8443/",
            "https://ninepaws.dpdns.org:8443/",
            "us-east-1",
            "ninepaws-images",
            "acc",
            "sec",
            true);
    service =
        new S3FileStorageServiceImpl(s3ClientProvider, properties, new ImageMagicBytesValidator());
  }

  @Test
  @DisplayName(
      "Uploads validated avatar to MinIO with path-style URL and Cache-Control, and ignores external URLs on delete")
  void shouldUploadAndManageDeletions() {
    when(s3ClientProvider.getIfAvailable()).thenReturn(s3Client);
    when(s3Client.putObject(any(PutObjectRequest.class), any(RequestBody.class)))
        .thenReturn(PutObjectResponse.builder().build());

    UUID userId = UUID.randomUUID();
    byte[] png = new byte[] {(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x01};
    String url =
        service.uploadAvatar(
            userId, new MockMultipartFile("file", "../hack.png", "image/png", png));

    assertThat(url)
        .startsWith("https://ninepaws.dpdns.org:8443/ninepaws-images/avatars/" + userId + "/")
        .endsWith(".png")
        .doesNotContain("hack");

    ArgumentCaptor<PutObjectRequest> putCaptor = ArgumentCaptor.forClass(PutObjectRequest.class);
    verify(s3Client).putObject(putCaptor.capture(), any(RequestBody.class));
    assertThat(putCaptor.getValue().bucket()).isEqualTo("ninepaws-images");
    assertThat(putCaptor.getValue().contentType()).isEqualTo("image/png");
    assertThat(putCaptor.getValue().cacheControl())
        .isEqualTo("public, max-age=31536000, immutable");

    // External Google URL must NOT call deleteObject
    service.deleteAvatarIfManaged("https://lh3.googleusercontent.com/a/avatar", false);
    verify(s3Client, never()).deleteObject(any(DeleteObjectRequest.class));

    // Managed MinIO URL MUST delete exact key
    service.deleteAvatarIfManaged(url, false);
    ArgumentCaptor<DeleteObjectRequest> deleteCaptor =
        ArgumentCaptor.forClass(DeleteObjectRequest.class);
    verify(s3Client).deleteObject(deleteCaptor.capture());
    assertThat(deleteCaptor.getValue().bucket()).isEqualTo("ninepaws-images");
    assertThat(deleteCaptor.getValue().key())
        .startsWith("avatars/" + userId + "/")
        .endsWith(".png");
  }

  @Test
  @DisplayName(
      "Returns 503 FILE_904 when S3Client unconfigured or MinIO throws SdkException; swallows best-effort delete failures")
  void shouldHandleUnconfiguredAndNetworkErrors() {
    UUID userId = UUID.randomUUID();
    byte[] jpeg = new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0x00};

    when(s3ClientProvider.getIfAvailable()).thenReturn(null);
    assertThatThrownBy(
            () ->
                service.uploadAvatar(
                    userId, new MockMultipartFile("file", "a.jpg", "image/jpeg", jpeg)))
        .isInstanceOf(BaseAppException.class)
        .extracting("errorCode")
        .isEqualTo(StorageErrorCode.FILE_STORAGE_UNAVAILABLE);

    when(s3ClientProvider.getIfAvailable()).thenReturn(s3Client);
    when(s3Client.deleteObject(any(DeleteObjectRequest.class)))
        .thenThrow(SdkClientException.create("MinIO down"));

    // Best-effort cleanup swallows error
    service.deleteAvatarIfManaged(
        "https://ninepaws.dpdns.org:8443/ninepaws-images/avatars/" + userId + "/old.png", false);

    // Strict delete throws FILE_904
    assertThatThrownBy(
            () ->
                service.deleteAvatarIfManaged(
                    "https://ninepaws.dpdns.org:8443/ninepaws-images/avatars/"
                        + userId
                        + "/old.png",
                    true))
        .isInstanceOf(BaseAppException.class)
        .extracting("errorCode")
        .isEqualTo(StorageErrorCode.FILE_STORAGE_UNAVAILABLE);
  }
}
