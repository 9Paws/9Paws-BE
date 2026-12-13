package com.ninepaws.backend.services.impl;

import com.ninepaws.backend.enums.RecurringFrequency;
import com.ninepaws.backend.exceptions.BaseAppException;
import com.ninepaws.backend.exceptions.error.RecurringErrorCode;
import java.time.LocalDate;
import java.time.YearMonth;
import org.springframework.stereotype.Component;

@Component
public class RecurringScheduleCalculator {

  public Integer normalizeDayOfPeriod(
      RecurringFrequency frequency, Integer dayOfPeriod, LocalDate startDate) {
    if (frequency == null) {
      throw new BaseAppException(RecurringErrorCode.RECURRING_DAY_OF_PERIOD_INVALID);
    }
    return switch (frequency) {
      case DAILY, YEARLY -> null;
      case WEEKLY -> {
        int resolved = dayOfPeriod != null ? dayOfPeriod : startDate.getDayOfWeek().getValue();
        if (resolved < 1 || resolved > 7) {
          throw new BaseAppException(RecurringErrorCode.RECURRING_DAY_OF_PERIOD_INVALID);
        }
        yield resolved;
      }
      case MONTHLY -> {
        int resolved = dayOfPeriod != null ? dayOfPeriod : startDate.getDayOfMonth();
        if (resolved < 1 || resolved > 31) {
          throw new BaseAppException(RecurringErrorCode.RECURRING_DAY_OF_PERIOD_INVALID);
        }
        yield resolved;
      }
    };
  }

  public LocalDate computeInitialNextOccurrence(
      LocalDate startDate, RecurringFrequency frequency, Integer normalizedDay) {
    return switch (frequency) {
      case DAILY, YEARLY -> startDate;
      case WEEKLY -> {
        int targetDow = normalizedDay != null ? normalizedDay : startDate.getDayOfWeek().getValue();
        int delta = (targetDow - startDate.getDayOfWeek().getValue() + 7) % 7;
        yield startDate.plusDays(delta);
      }
      case MONTHLY -> {
        int targetDay = normalizedDay != null ? normalizedDay : startDate.getDayOfMonth();
        YearMonth ym = YearMonth.from(startDate);
        LocalDate candidate = ym.atDay(Math.min(targetDay, ym.lengthOfMonth()));
        if (candidate.isBefore(startDate)) {
          YearMonth nextYm = ym.plusMonths(1);
          yield nextYm.atDay(Math.min(targetDay, nextYm.lengthOfMonth()));
        }
        yield candidate;
      }
    };
  }

  public LocalDate advanceOnePeriod(
      LocalDate currentDate,
      RecurringFrequency frequency,
      Integer originalDayOfPeriod,
      LocalDate startDate) {
    return switch (frequency) {
      case DAILY -> currentDate.plusDays(1);
      case WEEKLY -> currentDate.plusWeeks(1);
      case MONTHLY -> {
        int targetDay =
            originalDayOfPeriod != null ? originalDayOfPeriod : startDate.getDayOfMonth();
        YearMonth nextYm = YearMonth.from(currentDate).plusMonths(1);
        yield nextYm.atDay(Math.min(targetDay, nextYm.lengthOfMonth()));
      }
      case YEARLY -> {
        YearMonth targetYm = YearMonth.of(currentDate.getYear() + 1, startDate.getMonth());
        yield targetYm.atDay(Math.min(startDate.getDayOfMonth(), targetYm.lengthOfMonth()));
      }
    };
  }

  public LocalDate advanceStrictlyPast(
      LocalDate currentNextOccurrence,
      LocalDate today,
      RecurringFrequency frequency,
      Integer originalDayOfPeriod,
      LocalDate startDate) {
    LocalDate next =
        advanceOnePeriod(currentNextOccurrence, frequency, originalDayOfPeriod, startDate);
    while (!next.isAfter(today)) {
      next = advanceOnePeriod(next, frequency, originalDayOfPeriod, startDate);
    }
    return next;
  }

  public LocalDate resolveFirstOnOrAfter(
      LocalDate candidate,
      LocalDate minDate,
      RecurringFrequency frequency,
      Integer originalDayOfPeriod,
      LocalDate startDate) {
    LocalDate next = candidate;
    while (next.isBefore(minDate)) {
      next = advanceOnePeriod(next, frequency, originalDayOfPeriod, startDate);
    }
    return next;
  }
}
