package com.ninepaws.backend.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ninepaws.backend.dtos.provider.ProviderResponse;
import com.ninepaws.backend.entities.Provider;
import com.ninepaws.backend.enums.ProviderType;
import com.ninepaws.backend.repositories.ProviderRepository;
import com.ninepaws.backend.services.impl.ProviderServiceImpl;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ProviderServiceTest {

  @Mock private ProviderRepository providerRepository;

  @InjectMocks private ProviderServiceImpl providerService;

  @Test
  @DisplayName("getProviders maps vietqrSupported flag and normalizes blank keyword to null")
  void shouldReturnMappedProvidersAndNormalizeBlankKeyword() {
    UUID vcbId = UUID.randomUUID();
    UUID momoId = UUID.randomUUID();
    Provider vcb =
        Provider.builder()
            .id(vcbId)
            .code("VCB")
            .binCode("970436")
            .shortName("Vietcombank")
            .fullName("Ngân hàng TMCP Ngoại thương Việt Nam")
            .type(ProviderType.BANK)
            .logoUrl("https://cdn.vietqr.io/img/VCB.png")
            .build();
    Provider momo =
        Provider.builder()
            .id(momoId)
            .code("MOMO")
            .binCode(null)
            .shortName("MoMo")
            .fullName("Ví điện tử MoMo")
            .type(ProviderType.E_WALLET)
            .logoUrl(null)
            .build();

    when(providerRepository.searchProviders(null, false, null)).thenReturn(List.of(vcb, momo));

    List<ProviderResponse> result = providerService.getProviders(null, false, "   ");

    verify(providerRepository).searchProviders(null, false, null);
    assertThat(result).hasSize(2);
    assertThat(result.get(0).vietqrSupported()).isTrue();
    assertThat(result.get(0).binCode()).isEqualTo("970436");
    assertThat(result.get(1).vietqrSupported()).isFalse();
    assertThat(result.get(1).logoUrl()).isNull();
  }

  @Test
  @DisplayName("getProviders forwards trimmed keyword and filters")
  void shouldForwardTrimmedKeywordAndFilters() {
    when(providerRepository.searchProviders(ProviderType.BANK, true, "VCB")).thenReturn(List.of());

    List<ProviderResponse> result = providerService.getProviders(ProviderType.BANK, true, "  VCB ");

    verify(providerRepository).searchProviders(ProviderType.BANK, true, "VCB");
    assertThat(result).isEmpty();
  }
}
