package com.ninepaws.backend.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ninepaws.backend.enums.SplitMethod;
import com.ninepaws.backend.exceptions.BaseAppException;
import com.ninepaws.backend.exceptions.error.SplitBillErrorCode;
import com.ninepaws.backend.services.impl.SplitBillCalculator;
import com.ninepaws.backend.services.impl.SplitBillCalculator.ComputedItem;
import com.ninepaws.backend.services.impl.SplitBillCalculator.ComputedParticipant;
import com.ninepaws.backend.services.impl.SplitBillCalculator.ItemInput;
import com.ninepaws.backend.services.impl.SplitBillCalculator.ParticipantInput;
import com.ninepaws.backend.services.impl.SplitBillCalculator.SplitCalculationResult;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class SplitBillCalculatorTest {

  private SplitBillCalculator calculator;

  @BeforeEach
  void setUp() {
    calculator = new SplitBillCalculator();
  }

  @Test
  @DisplayName(
      "EQUAL: 1,000,000 / 3 assigns 333,334.00 to Host (autoBalanced) and 333,333.00 to friends; exact division sets autoBalanced=false")
  void shouldCalculateEqualWithAndWithoutRemainder() {
    List<ParticipantInput> threePeople =
        List.of(
            new ParticipantInput("Tiến", null, true, null, null),
            new ParticipantInput("Minh", null, false, null, null),
            new ParticipantInput("Lan", null, false, null, null));

    SplitCalculationResult remainderResult =
        calculator.calculate(
            new BigDecimal("1000000.00"), SplitMethod.EQUAL, threePeople, null, false);

    assertThat(remainderResult.totalAmount()).isEqualByComparingTo("1000000.00");
    assertThat(remainderResult.participants()).hasSize(3);
    ComputedParticipant host = remainderResult.participants().get(0);
    assertThat(host.amountOwed()).isEqualByComparingTo("333334.00");
    assertThat(host.isAutoBalanced()).isTrue();
    assertThat(remainderResult.participants().get(1).amountOwed())
        .isEqualByComparingTo("333333.00");
    assertThat(remainderResult.participants().get(1).isAutoBalanced()).isFalse();

    List<ParticipantInput> fivePeople =
        List.of(
            new ParticipantInput("Tiến", null, true, null, null),
            new ParticipantInput("A", null, false, null, null),
            new ParticipantInput("B", null, false, null, null),
            new ParticipantInput("C", null, false, null, null),
            new ParticipantInput("D", null, false, null, null));

    SplitCalculationResult evenResult =
        calculator.calculate(
            new BigDecimal("1850000.00"), SplitMethod.EQUAL, fivePeople, null, false);
    assertThat(evenResult.participants())
        .allSatisfy(
            p -> {
              assertThat(p.amountOwed()).isEqualByComparingTo("370000.00");
              assertThat(p.isAutoBalanced()).isFalse();
            });
  }

  @Test
  @DisplayName(
      "BY_ITEM: supports duplicate participant names via participantIndex and assigns remainder to Host when included or first sharer otherwise")
  void shouldCalculateByItemWithDuplicateNamesAndRemainderPlacement() {
    List<ParticipantInput> participants =
        List.of(
            new ParticipantInput("Tiến", null, true, null, null), // index 0 (Host)
            new ParticipantInput("Minh", null, false, null, null), // index 1
            new ParticipantInput("Tiến", null, false, null, null) // index 2 (Duplicate name!)
            );

    // Item 1: Lẩu Thái 100,000 shared by [0 (Host), 1, 2] -> Host gets 33,334, index 1 gets 33,333,
    // index 2 gets 33,333
    // Item 2: Trà sữa 2 x 50,001 = 100,002? Use odd 100,001 shared by [1, 2] -> Host NOT sharing ->
    // index 1 gets 50,001, index 2 gets 50,000
    List<ItemInput> items =
        List.of(
            new ItemInput("Lẩu Thái", 1, new BigDecimal("100000.00"), List.of(0, 1, 1, 2)),
            new ItemInput("Nước ngọt", 1, new BigDecimal("100001.00"), List.of(1, 2)));

    SplitCalculationResult result =
        calculator.calculate(
            new BigDecimal("200001.00"), SplitMethod.BY_ITEM, participants, items, false);

    assertThat(result.items()).hasSize(2);
    ComputedItem item1 = result.items().get(0);
    assertThat(item1.shares()).hasSize(3); // deduplicated [0, 1, 2]

    ComputedParticipant p0 = result.participants().get(0);
    ComputedParticipant p1 = result.participants().get(1);
    ComputedParticipant p2 = result.participants().get(2);

    assertThat(p0.amountOwed()).isEqualByComparingTo("33334.00");
    assertThat(p0.isAutoBalanced()).isTrue();
    assertThat(p1.amountOwed()).isEqualByComparingTo("83334.00"); // 33,333 + 50,001
    assertThat(p2.amountOwed()).isEqualByComparingTo("83333.00"); // 33,333 + 50,000

    BigDecimal totalSum =
        result.participants().stream()
            .map(ComputedParticipant::amountOwed)
            .reduce(BigDecimal.ZERO, BigDecimal::add);
    assertThat(totalSum).isEqualByComparingTo("200001.00");
  }

  @Test
  @DisplayName("CUSTOM: supports autoBalanceHost=true/false and enforces exact sums")
  void shouldCalculateCustomWithAutoBalanceAndValidateErrors() {
    List<ParticipantInput> customAuto =
        List.of(
            new ParticipantInput("Host", null, true, null, "Chịu phần dư"),
            new ParticipantInput("Lan", null, false, new BigDecimal("120000.00"), "2 ly"),
            new ParticipantInput("Minh", null, false, new BigDecimal("80000.00"), null));

    SplitCalculationResult result =
        calculator.calculate(
            new BigDecimal("350000.00"), SplitMethod.CUSTOM, customAuto, null, true);

    assertThat(result.participants().get(0).amountOwed()).isEqualByComparingTo("150000.00");
    assertThat(result.participants().get(0).isAutoBalanced()).isTrue();

    // AutoBalanceHost overflow -> SPLIT_704
    List<ParticipantInput> overflow =
        List.of(
            new ParticipantInput("Host", null, true, null, null),
            new ParticipantInput("Lan", null, false, new BigDecimal("400000.00"), null));
    assertThatThrownBy(
            () ->
                calculator.calculate(
                    new BigDecimal("350000.00"), SplitMethod.CUSTOM, overflow, null, true))
        .isInstanceOf(BaseAppException.class)
        .extracting("errorCode")
        .isEqualTo(SplitBillErrorCode.SPLIT_AMOUNT_MISMATCH);

    // Invalid participants (< 2 or 0 hosts or 2 hosts) -> SPLIT_703
    assertThatThrownBy(
            () ->
                calculator.calculate(
                    new BigDecimal("100000.00"),
                    SplitMethod.EQUAL,
                    List.of(new ParticipantInput("OnlyHost", null, true, null, null)),
                    null,
                    false))
        .isInstanceOf(BaseAppException.class)
        .extracting("errorCode")
        .isEqualTo(SplitBillErrorCode.SPLIT_PARTICIPANTS_INVALID);

    // BY_ITEM sum != totalAmount -> SPLIT_704
    assertThatThrownBy(
            () ->
                calculator.calculate(
                    new BigDecimal("500000.00"),
                    SplitMethod.BY_ITEM,
                    customAuto,
                    List.of(new ItemInput("Phở", 1, new BigDecimal("100000.00"), List.of(0, 1))),
                    false))
        .isInstanceOf(BaseAppException.class)
        .extracting("errorCode")
        .isEqualTo(SplitBillErrorCode.SPLIT_AMOUNT_MISMATCH);

    // BY_ITEM out of bounds index -> SPLIT_705
    assertThatThrownBy(
            () ->
                calculator.calculate(
                    new BigDecimal("100000.00"),
                    SplitMethod.BY_ITEM,
                    customAuto,
                    List.of(new ItemInput("Phở", 1, new BigDecimal("100000.00"), List.of(0, 9))),
                    false))
        .isInstanceOf(BaseAppException.class)
        .extracting("errorCode")
        .isEqualTo(SplitBillErrorCode.SPLIT_ITEMS_REQUIRED);
  }
}
