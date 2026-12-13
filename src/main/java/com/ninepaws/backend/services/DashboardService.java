package com.ninepaws.backend.services;

import com.ninepaws.backend.dtos.dashboard.DashboardResponse;
import com.ninepaws.backend.enums.PeriodType;
import java.util.UUID;

public interface DashboardService {

  DashboardResponse getDashboard(UUID userId, PeriodType periodType, Integer month, Integer year);
}
