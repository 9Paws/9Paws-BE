package com.ninepaws.backend.controllers;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ninepaws.backend.dtos.provider.ProviderResponse;
import com.ninepaws.backend.enums.ProviderType;
import com.ninepaws.backend.exceptions.GlobalExceptionHandler;
import com.ninepaws.backend.services.ProviderService;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

@ExtendWith(MockitoExtension.class)
class ProviderControllerTest {

  @Mock private ProviderService providerService;

  @InjectMocks private ProviderController providerController;

  private MockMvc mockMvc;

  @BeforeEach
  void setUp() {
    mockMvc =
        MockMvcBuilders.standaloneSetup(providerController)
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();
  }

  @Test
  @DisplayName("GET /api/v1/providers returns 200 OK with provider list")
  void shouldReturnProviders() throws Exception {
    UUID id = UUID.randomUUID();
    ProviderResponse vcb =
        new ProviderResponse(
            id,
            "VCB",
            "970436",
            "Vietcombank",
            "Ngân hàng TMCP Ngoại thương Việt Nam",
            ProviderType.BANK,
            "https://cdn.vietqr.io/img/VCB.png",
            true);
    when(providerService.getProviders(ProviderType.BANK, true, "vietcom")).thenReturn(List.of(vcb));

    mockMvc
        .perform(
            get("/api/v1/providers")
                .param("type", "BANK")
                .param("vietqrOnly", "true")
                .param("keyword", "vietcom"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.httpStatus").value(200))
        .andExpect(jsonPath("$.data[0].code").value("VCB"))
        .andExpect(jsonPath("$.data[0].binCode").value("970436"))
        .andExpect(jsonPath("$.data[0].vietqrSupported").value(true));
  }

  @Test
  @DisplayName("GET /api/v1/providers rejects invalid type enum with 400 Bad Request")
  void shouldReturn400WhenInvalidType() throws Exception {
    mockMvc
        .perform(get("/api/v1/providers").param("type", "INVALID"))
        .andExpect(status().isBadRequest());
  }
}
