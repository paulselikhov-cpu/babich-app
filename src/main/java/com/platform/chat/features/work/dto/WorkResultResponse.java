package com.platform.chat.features.work.dto;

import java.time.Instant;

public record WorkResultResponse(long coinsEarned, long xpEarned, long newCoinBalance,
                                 long newXp, int newEnergy, Instant nextWorkAt) {}
