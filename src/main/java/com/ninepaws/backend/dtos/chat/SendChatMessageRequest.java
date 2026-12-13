package com.ninepaws.backend.dtos.chat;

import com.ninepaws.backend.enums.ChatMode;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record SendChatMessageRequest(
    @NotNull(message = "Chế độ trò chuyện không được để trống") ChatMode chatMode,
    @NotBlank(message = "Nội dung tin nhắn không được để trống")
        @Size(max = 2000, message = "Nội dung tin nhắn tối đa 2000 ký tự")
        String content) {}
