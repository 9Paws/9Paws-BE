package com.ninepaws.backend.services;

import com.ninepaws.backend.dtos.provider.ProviderResponse;
import com.ninepaws.backend.enums.ProviderType;
import java.util.List;

public interface ProviderService {
  List<ProviderResponse> getProviders(ProviderType type, boolean vietqrOnly, String keyword);
}
