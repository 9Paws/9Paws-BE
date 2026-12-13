package com.ninepaws.backend.services.impl;

import java.util.UUID;
import org.springframework.ai.chat.model.ToolContext;

final class MiuMiuToolContextSupport {

  static final String USER_ID_KEY = "userId";

  private MiuMiuToolContextSupport() {}

  static UUID requireUserId(ToolContext toolContext) {
    if (toolContext == null || toolContext.getContext() == null) {
      throw new IllegalStateException("ToolContext is missing userId");
    }
    Object value = toolContext.getContext().get(USER_ID_KEY);
    if (value instanceof UUID userId) {
      return userId;
    }
    throw new IllegalStateException("ToolContext contains missing or invalid userId");
  }
}
