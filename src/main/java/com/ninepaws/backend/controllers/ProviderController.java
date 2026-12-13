package com.ninepaws.backend.controllers;

import com.ninepaws.backend.dtos.provider.ProviderResponse;
import com.ninepaws.backend.dtos.response.base.SingleResponse;
import com.ninepaws.backend.enums.ProviderType;
import com.ninepaws.backend.services.ProviderService;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/providers")
@RequiredArgsConstructor
public class ProviderController extends AbstractBaseController {

  private final ProviderService providerService;

  @GetMapping
  public ResponseEntity<SingleResponse<List<ProviderResponse>>> getProviders(
      @RequestParam(required = false) ProviderType type,
      @RequestParam(defaultValue = "false") boolean vietqrOnly,
      @RequestParam(required = false) String keyword) {
    List<ProviderResponse> providers = providerService.getProviders(type, vietqrOnly, keyword);
    return success(providers, "Lấy danh sách ngân hàng và ví điện tử thành công");
  }
}
