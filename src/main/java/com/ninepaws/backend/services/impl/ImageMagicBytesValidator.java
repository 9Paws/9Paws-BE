package com.ninepaws.backend.services.impl;

import com.ninepaws.backend.constants.FileStorageConstants;
import com.ninepaws.backend.exceptions.BaseAppException;
import com.ninepaws.backend.exceptions.error.StorageErrorCode;
import java.io.IOException;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

@Component
public class ImageMagicBytesValidator {

  public record ValidatedImage(byte[] bytes, String contentType, String extension) {}

  public ValidatedImage validateAndDetect(MultipartFile file) {
    if (file == null || file.isEmpty()) {
      throw new BaseAppException(StorageErrorCode.FILE_EMPTY);
    }
    if (file.getSize() > FileStorageConstants.MAX_AVATAR_SIZE_BYTES) {
      throw new BaseAppException(StorageErrorCode.FILE_TOO_LARGE);
    }

    byte[] bytes;
    try {
      bytes = file.getBytes();
    } catch (IOException ex) {
      throw new BaseAppException(StorageErrorCode.FILE_EMPTY);
    }

    if (bytes.length == 0) {
      throw new BaseAppException(StorageErrorCode.FILE_EMPTY);
    }
    if (bytes.length > FileStorageConstants.MAX_AVATAR_SIZE_BYTES) {
      throw new BaseAppException(StorageErrorCode.FILE_TOO_LARGE);
    }

    if (isJpeg(bytes)) {
      return new ValidatedImage(bytes, "image/jpeg", "jpg");
    }
    if (isPng(bytes)) {
      return new ValidatedImage(bytes, "image/png", "png");
    }
    if (isWebp(bytes)) {
      return new ValidatedImage(bytes, "image/webp", "webp");
    }

    throw new BaseAppException(StorageErrorCode.FILE_TYPE_NOT_ALLOWED);
  }

  private boolean isJpeg(byte[] bytes) {
    return bytes.length >= 3
        && (bytes[0] & 0xFF) == 0xFF
        && (bytes[1] & 0xFF) == 0xD8
        && (bytes[2] & 0xFF) == 0xFF;
  }

  private boolean isPng(byte[] bytes) {
    return bytes.length >= 8
        && (bytes[0] & 0xFF) == 0x89
        && bytes[1] == 0x50
        && bytes[2] == 0x4E
        && bytes[3] == 0x47
        && bytes[4] == 0x0D
        && bytes[5] == 0x0A
        && bytes[6] == 0x1A
        && bytes[7] == 0x0A;
  }

  private boolean isWebp(byte[] bytes) {
    return bytes.length >= 12
        && bytes[0] == 'R'
        && bytes[1] == 'I'
        && bytes[2] == 'F'
        && bytes[3] == 'F'
        && bytes[8] == 'W'
        && bytes[9] == 'E'
        && bytes[10] == 'B'
        && bytes[11] == 'P';
  }
}
