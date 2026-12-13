package com.ninepaws.backend.dtos.splitbill;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public record SplitBillItemResponse(
    UUID id,
    String name,
    int quantity,
    BigDecimal unitPrice,
    BigDecimal totalPrice,
    List<ShareDetail> shares) {

  public record ShareDetail(UUID participantId, String participantName, BigDecimal sharedAmount) {}
}
