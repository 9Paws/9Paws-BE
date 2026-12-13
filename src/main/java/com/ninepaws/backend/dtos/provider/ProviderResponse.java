package com.ninepaws.backend.dtos.provider;

import com.ninepaws.backend.entities.Provider;
import com.ninepaws.backend.enums.ProviderType;
import java.util.UUID;

public record ProviderResponse(
    UUID id,
    String code,
    String binCode,
    String shortName,
    String fullName,
    ProviderType type,
    String logoUrl,
    boolean vietqrSupported) {

  public static ProviderResponse from(Provider provider) {
    if (provider == null) {
      return null;
    }
    boolean supportsVietQr = provider.getBinCode() != null && !provider.getBinCode().isBlank();
    return new ProviderResponse(
        provider.getId(),
        provider.getCode(),
        provider.getBinCode(),
        provider.getShortName(),
        provider.getFullName(),
        provider.getType(),
        provider.getLogoUrl(),
        supportsVietQr);
  }
}
