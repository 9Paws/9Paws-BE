package com.ninepaws.backend.services.impl;

import com.ninepaws.backend.dtos.provider.ProviderResponse;
import com.ninepaws.backend.enums.ProviderType;
import com.ninepaws.backend.repositories.ProviderRepository;
import com.ninepaws.backend.services.ProviderService;
import com.ninepaws.backend.utils.QueryUtils;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ProviderServiceImpl implements ProviderService {

  private final ProviderRepository providerRepository;

  @Override
  @Transactional(readOnly = true)
  public List<ProviderResponse> getProviders(
      ProviderType type, boolean vietqrOnly, String keyword) {
    String normalizedKeyword = QueryUtils.normalizeAndEscapeLike(keyword);
    return providerRepository.searchProviders(type, vietqrOnly, normalizedKeyword).stream()
        .map(ProviderResponse::from)
        .toList();
  }
}
