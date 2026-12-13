package com.ninepaws.backend.controllers;

import com.ninepaws.backend.dtos.dashboard.DashboardResponse;
import com.ninepaws.backend.dtos.response.base.SingleResponse;
import com.ninepaws.backend.enums.PeriodType;
import com.ninepaws.backend.security.SecurityUtils;
import com.ninepaws.backend.services.DashboardService;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/dashboard")
@RequiredArgsConstructor
public class DashboardController extends AbstractBaseController {

  private final DashboardService dashboardService;

  @GetMapping
  public ResponseEntity<SingleResponse<DashboardResponse>> getDashboard(
      @RequestParam(required = false, defaultValue = "MONTHLY") PeriodType periodType,
      @RequestParam(required = false) Integer month,
      @RequestParam(required = false) Integer year) {
    UUID currentUserId = SecurityUtils.getCurrentUserId();
    return success(
        dashboardService.getDashboard(currentUserId, periodType, month, year),
        "Lấy thống kê tổng quan thành công");
  }
}
