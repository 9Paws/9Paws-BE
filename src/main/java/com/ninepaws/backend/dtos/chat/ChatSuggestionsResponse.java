package com.ninepaws.backend.dtos.chat;

import java.util.List;

public record ChatSuggestionsResponse(
    List<String> advisorSuggestions, List<String> addTransactionSuggestions) {}
