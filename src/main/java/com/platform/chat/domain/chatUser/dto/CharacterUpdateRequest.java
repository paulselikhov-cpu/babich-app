package com.platform.chat.domain.chatUser.dto;

import com.platform.chat.domain.chatUser.enums.ChatRole;
import com.platform.chat.domain.chatUser.enums.CivicRole;
import com.platform.chat.domain.chatUser.enums.Profession;

/**
 * Обновление полей персонажа из админской таблицы «Персонажи района».
 * Все поля опциональны: null — не менять.
 */
public record CharacterUpdateRequest(
        ChatRole role,
        CivicRole civicRole,
        Profession profession,
        Long coinBalance,
        Integer energy,
        Integer rating,
        Long xpUser
) {
}
