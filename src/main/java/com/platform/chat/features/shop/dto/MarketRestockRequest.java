package com.platform.chat.features.shop.dto;

import jakarta.validation.constraints.NotNull;

import java.util.UUID;

public record MarketRestockRequest(@NotNull UUID requestId, @NotNull MarketRestockQuote quote) {}
