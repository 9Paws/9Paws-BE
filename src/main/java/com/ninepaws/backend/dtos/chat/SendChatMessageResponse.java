package com.ninepaws.backend.dtos.chat;

public record SendChatMessageResponse(
    ChatMessageResponse userMessage, ChatMessageResponse botMessage) {}
