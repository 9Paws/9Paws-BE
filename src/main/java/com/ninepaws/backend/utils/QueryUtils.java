package com.ninepaws.backend.utils;

public final class QueryUtils {

  private QueryUtils() {
    // Utility class
  }

  public static String normalizeAndEscapeLike(String keyword) {
    if (keyword == null || keyword.isBlank()) {
      return null;
    }
    return keyword.trim().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
  }
}
