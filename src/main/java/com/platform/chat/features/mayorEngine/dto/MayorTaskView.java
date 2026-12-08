package com.platform.chat.features.mayorEngine.dto;

public record MayorTaskView(
        String code,
        String title,
        String description,
        boolean mandatory,
        boolean repeatable,
        long progress,
        int targetCount,
        long rewardXp,
        int progressPercent,
        long completedCycles,
        MayorTaskStatus status
) {
}
