package com.platform.chat.engines.application.enums;

import lombok.Getter;

@Getter
public enum ApplicationMessageKey {
    CHARACTER_NOT_FOUND("application.character.not-found"),
    BUSINESS_PERMITTED("application.business.approved"),
    CANCELED("application.canceled"),
    APPLICATION_ALREADY_PENDING("application.already-pending");

    private final String code;

    ApplicationMessageKey(String code) {
        this.code = code;
    }

}
