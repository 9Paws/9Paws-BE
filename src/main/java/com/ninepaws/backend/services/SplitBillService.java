package com.ninepaws.backend.services;

import com.ninepaws.backend.dtos.splitbill.CreateSplitBillRequest;
import com.ninepaws.backend.dtos.splitbill.PublicSplitBillResponse;
import com.ninepaws.backend.dtos.splitbill.SplitBillDetailResponse;
import com.ninepaws.backend.dtos.splitbill.SplitBillSummaryResponse;
import com.ninepaws.backend.enums.ParticipantPaymentStatus;
import com.ninepaws.backend.enums.SplitBillParticipantFilter;
import com.ninepaws.backend.enums.SplitBillStatus;
import java.util.UUID;
import org.springframework.data.domain.Page;

public interface SplitBillService {

  Page<SplitBillSummaryResponse> getSplitBills(
      UUID userId, SplitBillStatus status, String keyword, int page, int size);

  SplitBillDetailResponse getSplitBillDetail(
      UUID userId, UUID billId, SplitBillParticipantFilter participantFilter);

  SplitBillDetailResponse createSplitBill(UUID userId, CreateSplitBillRequest request);

  SplitBillDetailResponse updateParticipantPaymentStatus(
      UUID userId, UUID billId, UUID participantId, ParticipantPaymentStatus targetStatus);

  void deleteSplitBill(UUID userId, UUID billId);

  PublicSplitBillResponse getPublicSplitBill(String shareToken);

  PublicSplitBillResponse confirmPublicTransfer(String shareToken, UUID participantId);
}
