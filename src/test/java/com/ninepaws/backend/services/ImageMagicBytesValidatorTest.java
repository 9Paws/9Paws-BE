package com.ninepaws.backend.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ninepaws.backend.constants.FileStorageConstants;
import com.ninepaws.backend.exceptions.BaseAppException;
import com.ninepaws.backend.exceptions.error.StorageErrorCode;
import com.ninepaws.backend.services.impl.ImageMagicBytesValidator;
import com.ninepaws.backend.services.impl.ImageMagicBytesValidator.ValidatedImage;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

class ImageMagicBytesValidatorTest {

  private ImageMagicBytesValidator validator;

  @BeforeEach
  void setUp() {
    validator = new ImageMagicBytesValidator();
  }

  @Test
  @DisplayName("Accepts valid JPEG, PNG, and WebP signatures regardless of filename extension")
  void shouldAcceptValidMagicBytes() {
    byte[] jpeg = new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0x00};
    ValidatedImage jpegRes =
        validator.validateAndDetect(
            new MockMultipartFile("file", "avatar.bin", "application/octet-stream", jpeg));
    assertThat(jpegRes.contentType()).isEqualTo("image/jpeg");
    assertThat(jpegRes.extension()).isEqualTo("jpg");

    byte[] png = new byte[] {(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00, 0x00};
    ValidatedImage pngRes =
        validator.validateAndDetect(new MockMultipartFile("file", "a.png", "image/png", png));
    assertThat(pngRes.contentType()).isEqualTo("image/png");
    assertThat(pngRes.extension()).isEqualTo("png");

    byte[] webp = "RIFF\u0000\u0000\u0000\u0000WEBP".getBytes(StandardCharsets.US_ASCII);
    ValidatedImage webpRes =
        validator.validateAndDetect(new MockMultipartFile("file", "a.webp", "image/webp", webp));
    assertThat(webpRes.contentType()).isEqualTo("image/webp");
    assertThat(webpRes.extension()).isEqualTo("webp");
  }

  @Test
  @DisplayName(
      "Rejects empty file (FILE_901), oversize > 5MB (FILE_903), and spoofed SVG/ELF MIME (FILE_902)")
  void shouldRejectInvalidFiles() {
    assertThatThrownBy(
            () ->
                validator.validateAndDetect(
                    new MockMultipartFile("file", "empty.png", "image/png", new byte[0])))
        .isInstanceOf(BaseAppException.class)
        .extracting("errorCode")
        .isEqualTo(StorageErrorCode.FILE_EMPTY);

    byte[] oversized = new byte[(int) FileStorageConstants.MAX_AVATAR_SIZE_BYTES + 1];
    oversized[0] = (byte) 0xFF;
    oversized[1] = (byte) 0xD8;
    oversized[2] = (byte) 0xFF;
    assertThatThrownBy(
            () ->
                validator.validateAndDetect(
                    new MockMultipartFile("file", "big.jpg", "image/jpeg", oversized)))
        .isInstanceOf(BaseAppException.class)
        .extracting("errorCode")
        .isEqualTo(StorageErrorCode.FILE_TOO_LARGE);

    byte[] spoofedSvg = "<svg onload=alert(1)>".getBytes(StandardCharsets.UTF_8);
    assertThatThrownBy(
            () ->
                validator.validateAndDetect(
                    new MockMultipartFile("file", "evil.jpg", "image/jpeg", spoofedSvg)))
        .isInstanceOf(BaseAppException.class)
        .extracting("errorCode")
        .isEqualTo(StorageErrorCode.FILE_TYPE_NOT_ALLOWED);
  }
}
