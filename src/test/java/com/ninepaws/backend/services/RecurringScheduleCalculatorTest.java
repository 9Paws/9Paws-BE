package com.ninepaws.backend.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ninepaws.backend.enums.RecurringFrequency;
import com.ninepaws.backend.exceptions.BaseAppException;
import com.ninepaws.backend.exceptions.error.RecurringErrorCode;
import com.ninepaws.backend.services.impl.RecurringScheduleCalculator;
import java.time.LocalDate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class RecurringScheduleCalculatorTest {

  private final RecurringScheduleCalculator calculator = new RecurringScheduleCalculator();

  @Test
  @DisplayName(
      "MONTHLY with dayOfPeriod=31 clamps 2026-01-31 -> 2026-02-28 -> 2026-03-31 -> 2026-04-30")
  void shouldClampMonthEndAndRestoreOriginalDayOfPeriod() {
    LocalDate start = LocalDate.of(2026, 1, 31);
    Integer day = calculator.normalizeDayOfPeriod(RecurringFrequency.MONTHLY, 31, start);
    LocalDate first =
        calculator.computeInitialNextOccurrence(start, RecurringFrequency.MONTHLY, day);
    assertThat(first).isEqualTo(LocalDate.of(2026, 1, 31));

    LocalDate feb = calculator.advanceOnePeriod(first, RecurringFrequency.MONTHLY, day, start);
    assertThat(feb).isEqualTo(LocalDate.of(2026, 2, 28));

    LocalDate mar = calculator.advanceOnePeriod(feb, RecurringFrequency.MONTHLY, day, start);
    assertThat(mar).isEqualTo(LocalDate.of(2026, 3, 31));

    LocalDate apr = calculator.advanceOnePeriod(mar, RecurringFrequency.MONTHLY, day, start);
    assertThat(apr).isEqualTo(LocalDate.of(2026, 4, 30));

    // Initial occurrence rolls to next month when startDate is past dayOfPeriod
    LocalDate nextMonthStart =
        calculator.computeInitialNextOccurrence(
            LocalDate.of(2026, 5, 20), RecurringFrequency.MONTHLY, 10);
    assertThat(nextMonthStart).isEqualTo(LocalDate.of(2026, 6, 10));
  }

  @Test
  @DisplayName("YEARLY handles leap day 29/02 -> 28/02 -> 29/02 and WEEKLY validates 1..7")
  void shouldHandleLeapYearAndWeeklyBoundaries() {
    LocalDate leapStart = LocalDate.of(2024, 2, 29);
    LocalDate y2025 =
        calculator.advanceOnePeriod(leapStart, RecurringFrequency.YEARLY, null, leapStart);
    assertThat(y2025).isEqualTo(LocalDate.of(2025, 2, 28));
    LocalDate y2028 =
        calculator.advanceOnePeriod(
            LocalDate.of(2027, 2, 28), RecurringFrequency.YEARLY, null, leapStart);
    assertThat(y2028).isEqualTo(LocalDate.of(2028, 2, 29));

    // Monday 2026-10-05 with target Sunday (7) -> 2026-10-11
    LocalDate mon = LocalDate.of(2026, 10, 5);
    assertThat(calculator.computeInitialNextOccurrence(mon, RecurringFrequency.WEEKLY, 7))
        .isEqualTo(LocalDate.of(2026, 10, 11));
    // Thursday 2026-10-08 with target Monday (1) -> next Monday 2026-10-12
    assertThat(
            calculator.computeInitialNextOccurrence(
                LocalDate.of(2026, 10, 8), RecurringFrequency.WEEKLY, 1))
        .isEqualTo(LocalDate.of(2026, 10, 12));

    assertThatThrownBy(() -> calculator.normalizeDayOfPeriod(RecurringFrequency.WEEKLY, 8, mon))
        .isInstanceOf(BaseAppException.class)
        .extracting("errorCode")
        .isEqualTo(RecurringErrorCode.RECURRING_DAY_OF_PERIOD_INVALID);

    assertThatThrownBy(() -> calculator.normalizeDayOfPeriod(RecurringFrequency.MONTHLY, 32, mon))
        .isInstanceOf(BaseAppException.class)
        .extracting("errorCode")
        .isEqualTo(RecurringErrorCode.RECURRING_DAY_OF_PERIOD_INVALID);
  }

  @Test
  @DisplayName("advanceStrictlyPast skips overdue gap so scheduler catches up to next future date")
  void shouldAdvanceStrictlyPastTodayAfterDowntime() {
    LocalDate start = LocalDate.of(2026, 10, 1);
    LocalDate next =
        calculator.advanceStrictlyPast(
            LocalDate.of(2026, 10, 1),
            LocalDate.of(2026, 10, 4),
            RecurringFrequency.DAILY,
            null,
            start);
    assertThat(next).isEqualTo(LocalDate.of(2026, 10, 5));
  }
}
