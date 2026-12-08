package com.platform.chat.features.mayorEngine.dto;

import java.util.List;

public record MayorLevelView(
        int levelNumber,
        long xpThreshold,
        String mayorFeatures,
        boolean unlocked,
        List<MayorTaskView> tasks
) {
}
