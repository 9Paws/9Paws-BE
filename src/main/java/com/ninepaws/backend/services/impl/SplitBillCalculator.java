package com.ninepaws.backend.services.impl;

import com.ninepaws.backend.enums.SplitMethod;
import com.ninepaws.backend.exceptions.BaseAppException;
import com.ninepaws.backend.exceptions.error.SplitBillErrorCode;
import com.ninepaws.backend.utils.MoneyUtils;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Component;

@Component
public class SplitBillCalculator {

  private static final BigDecimal MIN_BILL_AMOUNT = new BigDecimal("0.01");
  private static final BigDecimal MAX_AMOUNT = new BigDecimal("9999999999999999.99");
  private static final int MIN_PARTICIPANTS = 2;
  private static final int MAX_PARTICIPANTS = 50;

  public record ParticipantInput(
      String name, String avatarUrl, boolean isHost, BigDecimal amountOwed, String customNote) {}

  public record ItemInput(
      String name, int quantity, BigDecimal unitPrice, List<Integer> sharedParticipantIndexes) {}

  public record ComputedParticipant(
      int index,
      String name,
      String avatarUrl,
      boolean isHost,
      boolean isAutoBalanced,
      BigDecimal amountOwed,
      String customNote) {}

  public record ComputedItemShare(int participantIndex, BigDecimal sharedAmount) {}

  public record ComputedItem(
      String name,
      int quantity,
      BigDecimal unitPrice,
      BigDecimal totalPrice,
      List<ComputedItemShare> shares) {}

  public record SplitCalculationResult(
      BigDecimal totalAmount, List<ComputedParticipant> participants, List<ComputedItem> items) {}

  public SplitCalculationResult calculate(
      BigDecimal totalAmount,
      SplitMethod splitMethod,
      List<ParticipantInput> participants,
      List<ItemInput> items,
      boolean autoBalanceHost) {
    validateAmount(totalAmount, MIN_BILL_AMOUNT);
    BigDecimal scaledTotal = MoneyUtils.scale(totalAmount);

    if (participants == null
        || participants.size() < MIN_PARTICIPANTS
        || participants.size() > MAX_PARTICIPANTS) {
      throw new BaseAppException(SplitBillErrorCode.SPLIT_PARTICIPANTS_INVALID);
    }

    int hostIndex = validateAndLocateHost(participants);

    return switch (splitMethod) {
      case EQUAL -> calculateEqual(scaledTotal, participants, hostIndex);
      case BY_ITEM -> calculateByItem(scaledTotal, participants, items, hostIndex);
      case CUSTOM -> calculateCustom(scaledTotal, participants, autoBalanceHost);
    };
  }

  private int validateAndLocateHost(List<ParticipantInput> participants) {
    int hostIndex = -1;
    int hostCount = 0;
    int nonHostCount = 0;
    for (int i = 0; i < participants.size(); i++) {
      ParticipantInput p = participants.get(i);
      if (p == null || p.name() == null || p.name().isBlank()) {
        throw new BaseAppException(SplitBillErrorCode.SPLIT_PARTICIPANTS_INVALID);
      }
      if (p.isHost()) {
        hostIndex = i;
        hostCount++;
      } else {
        nonHostCount++;
      }
    }
    if (hostCount != 1 || nonHostCount < 1) {
      throw new BaseAppException(SplitBillErrorCode.SPLIT_PARTICIPANTS_INVALID);
    }
    return hostIndex;
  }

  private SplitCalculationResult calculateEqual(
      BigDecimal scaledTotal, List<ParticipantInput> participants, int hostIndex) {
    int count = participants.size();
    BigDecimal baseShare = scaledTotal.divide(BigDecimal.valueOf(count), 0, RoundingMode.DOWN);
    BigDecimal remainder = scaledTotal.subtract(baseShare.multiply(BigDecimal.valueOf(count)));
    boolean hostBalanced = remainder.compareTo(BigDecimal.ZERO) != 0;

    List<ComputedParticipant> computed = new ArrayList<>(count);
    for (int i = 0; i < count; i++) {
      ParticipantInput input = participants.get(i);
      boolean isHost = i == hostIndex;
      BigDecimal owed =
          isHost ? MoneyUtils.scale(baseShare.add(remainder)) : MoneyUtils.scale(baseShare);
      computed.add(
          new ComputedParticipant(
              i,
              input.name().trim(),
              trimOrNull(input.avatarUrl()),
              isHost,
              isHost && hostBalanced,
              owed,
              trimOrNull(input.customNote())));
    }
    return new SplitCalculationResult(scaledTotal, computed, List.of());
  }

  private SplitCalculationResult calculateByItem(
      BigDecimal scaledTotal,
      List<ParticipantInput> participants,
      List<ItemInput> items,
      int hostIndex) {
    if (items == null || items.isEmpty()) {
      throw new BaseAppException(SplitBillErrorCode.SPLIT_ITEMS_REQUIRED);
    }

    int n = participants.size();
    BigDecimal[] participantSums = new BigDecimal[n];
    boolean[] autoBalancedFlags = new boolean[n];
    for (int i = 0; i < n; i++) {
      participantSums[i] = MoneyUtils.ZERO;
    }

    BigDecimal totalItemSum = MoneyUtils.ZERO;
    List<ComputedItem> computedItems = new ArrayList<>(items.size());

    for (ItemInput item : items) {
      if (item == null || item.name() == null || item.name().isBlank() || item.quantity() < 1) {
        throw new BaseAppException(SplitBillErrorCode.SPLIT_ITEMS_REQUIRED);
      }
      validateAmount(item.unitPrice(), MIN_BILL_AMOUNT);
      BigDecimal scaledUnitPrice = MoneyUtils.scale(item.unitPrice());
      BigDecimal itemTotal =
          MoneyUtils.scale(scaledUnitPrice.multiply(BigDecimal.valueOf(item.quantity())));
      validateAmount(itemTotal, MIN_BILL_AMOUNT);

      List<Integer> rawIndexes = item.sharedParticipantIndexes();
      if (rawIndexes == null || rawIndexes.isEmpty()) {
        throw new BaseAppException(SplitBillErrorCode.SPLIT_ITEMS_REQUIRED);
      }
      Set<Integer> uniqueSet = new LinkedHashSet<>();
      for (Integer idx : rawIndexes) {
        if (idx == null || idx < 0 || idx >= n) {
          throw new BaseAppException(SplitBillErrorCode.SPLIT_ITEMS_REQUIRED);
        }
        uniqueSet.add(idx);
      }
      List<Integer> uniqueIndexes = new ArrayList<>(uniqueSet);
      int k = uniqueIndexes.size();

      BigDecimal itemBase = itemTotal.divide(BigDecimal.valueOf(k), 0, RoundingMode.DOWN);
      BigDecimal itemRemainder = itemTotal.subtract(itemBase.multiply(BigDecimal.valueOf(k)));
      int remainderRecipient = uniqueSet.contains(hostIndex) ? hostIndex : uniqueIndexes.get(0);
      boolean hasRemainder = itemRemainder.compareTo(BigDecimal.ZERO) != 0;

      List<ComputedItemShare> shares = new ArrayList<>(k);
      for (int idx : uniqueIndexes) {
        BigDecimal shareAmount =
            idx == remainderRecipient
                ? MoneyUtils.scale(itemBase.add(itemRemainder))
                : MoneyUtils.scale(itemBase);
        shares.add(new ComputedItemShare(idx, shareAmount));
        participantSums[idx] = MoneyUtils.scale(participantSums[idx].add(shareAmount));
        if (idx == remainderRecipient && hasRemainder) {
          autoBalancedFlags[idx] = true;
        }
      }

      totalItemSum = MoneyUtils.scale(totalItemSum.add(itemTotal));
      computedItems.add(
          new ComputedItem(
              item.name().trim(), item.quantity(), scaledUnitPrice, itemTotal, shares));
    }

    if (totalItemSum.compareTo(scaledTotal) != 0) {
      throw new BaseAppException(SplitBillErrorCode.SPLIT_AMOUNT_MISMATCH);
    }

    List<ComputedParticipant> computedParticipants = new ArrayList<>(n);
    for (int i = 0; i < n; i++) {
      ParticipantInput input = participants.get(i);
      computedParticipants.add(
          new ComputedParticipant(
              i,
              input.name().trim(),
              trimOrNull(input.avatarUrl()),
              input.isHost(),
              autoBalancedFlags[i],
              MoneyUtils.scale(participantSums[i]),
              trimOrNull(input.customNote())));
    }
    return new SplitCalculationResult(scaledTotal, computedParticipants, computedItems);
  }

  private SplitCalculationResult calculateCustom(
      BigDecimal scaledTotal, List<ParticipantInput> participants, boolean autoBalanceHost) {
    int n = participants.size();
    List<ComputedParticipant> computed = new ArrayList<>(n);

    if (autoBalanceHost) {
      BigDecimal friendsSum = MoneyUtils.ZERO;
      for (ParticipantInput input : participants) {
        if (!input.isHost()) {
          validateAmount(input.amountOwed(), BigDecimal.ZERO);
          friendsSum = MoneyUtils.scale(friendsSum.add(MoneyUtils.scale(input.amountOwed())));
        }
      }
      BigDecimal hostOwed = MoneyUtils.scale(scaledTotal.subtract(friendsSum));
      if (hostOwed.compareTo(BigDecimal.ZERO) < 0) {
        throw new BaseAppException(SplitBillErrorCode.SPLIT_AMOUNT_MISMATCH);
      }

      for (int i = 0; i < n; i++) {
        ParticipantInput input = participants.get(i);
        BigDecimal owed = input.isHost() ? hostOwed : MoneyUtils.scale(input.amountOwed());
        computed.add(
            new ComputedParticipant(
                i,
                input.name().trim(),
                trimOrNull(input.avatarUrl()),
                input.isHost(),
                input.isHost(),
                owed,
                trimOrNull(input.customNote())));
      }
      return new SplitCalculationResult(scaledTotal, computed, List.of());
    }

    BigDecimal totalAllocated = MoneyUtils.ZERO;
    for (int i = 0; i < n; i++) {
      ParticipantInput input = participants.get(i);
      validateAmount(input.amountOwed(), BigDecimal.ZERO);
      BigDecimal owed = MoneyUtils.scale(input.amountOwed());
      totalAllocated = MoneyUtils.scale(totalAllocated.add(owed));
      computed.add(
          new ComputedParticipant(
              i,
              input.name().trim(),
              trimOrNull(input.avatarUrl()),
              input.isHost(),
              false,
              owed,
              trimOrNull(input.customNote())));
    }

    if (totalAllocated.compareTo(scaledTotal) != 0) {
      throw new BaseAppException(SplitBillErrorCode.SPLIT_AMOUNT_MISMATCH);
    }
    return new SplitCalculationResult(scaledTotal, computed, List.of());
  }

  private void validateAmount(BigDecimal value, BigDecimal minInclusive) {
    if (value == null
        || value.compareTo(minInclusive) < 0
        || value.compareTo(MAX_AMOUNT) > 0
        || Math.max(0, value.stripTrailingZeros().scale()) > 2) {
      throw new BaseAppException(SplitBillErrorCode.SPLIT_AMOUNT_INVALID);
    }
  }

  private String trimOrNull(String value) {
    if (value == null || value.isBlank()) {
      return null;
    }
    return value.trim();
  }
}
