package com.ninepaws.backend.utils;

import com.ninepaws.backend.exceptions.AppErrorCode;
import com.ninepaws.backend.exceptions.BaseAppException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;

public final class PeriodUtils {

  public static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
  public static final int MIN_YEAR = 2000;
  public static final int MAX_YEAR = 2100;

  private PeriodUtils() {
    // Utility class
  }

  public record InstantRange(Instant start, Instant end) {}

  public static LocalDate today(Clock clock) {
    Clock effectiveClock = clock != null ? clock : Clock.system(BUSINESS_ZONE);
    return LocalDate.now(effectiveClock.withZone(BUSINESS_ZONE));
  }

  public static int resolveMonthOrDefault(Integer month, Clock clock) {
    return month != null ? month : today(clock).getMonthValue();
  }

  public static int resolveYearOrDefault(Integer year, Clock clock) {
    return year != null ? year : today(clock).getYear();
  }

  public static void validateYear(int year, AppErrorCode errorCode) {
    if (year < MIN_YEAR || year > MAX_YEAR) {
      throw new BaseAppException(errorCode);
    }
  }

  public static void validateMonthYear(int month, int year, AppErrorCode errorCode) {
    if (month < 1 || month > 12 || year < MIN_YEAR || year > MAX_YEAR) {
      throw new BaseAppException(errorCode);
    }
  }

  public static InstantRange monthRange(int year, int month) {
    YearMonth ym = YearMonth.of(year, month);
    return monthSpanRange(ym, ym);
  }

  public static InstantRange monthSpanRange(YearMonth startMonth, YearMonth endMonthInclusive) {
    Instant start = startMonth.atDay(1).atStartOfDay(BUSINESS_ZONE).toInstant();
    Instant end = endMonthInclusive.plusMonths(1).atDay(1).atStartOfDay(BUSINESS_ZONE).toInstant();
    return new InstantRange(start, end);
  }

  public static InstantRange yearRange(int year) {
    Instant start = LocalDate.of(year, 1, 1).atStartOfDay(BUSINESS_ZONE).toInstant();
    Instant end = LocalDate.of(year + 1, 1, 1).atStartOfDay(BUSINESS_ZONE).toInstant();
    return new InstantRange(start, end);
  }

  public static int daysRemainingInMonth(int year, int month, Clock clock) {
    LocalDate today = today(clock);
    YearMonth currentYm = YearMonth.from(today);
    YearMonth targetYm = YearMonth.of(year, month);

    if (targetYm.isBefore(currentYm)) {
      return 0;
    }
    if (targetYm.isAfter(currentYm)) {
      return targetYm.lengthOfMonth();
    }
    return targetYm.lengthOfMonth() - today.getDayOfMonth();
  }
}
