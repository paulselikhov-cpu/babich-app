package com.platform.chat.domain.location.dto;

import com.platform.chat.domain.location.entity.Location;
import com.platform.chat.domain.location.enums.LocationUserRole;
import com.platform.chat.domain.location.enums.LocationType;
import lombok.Data;
import java.time.LocalDateTime;

@Data
public class LocationResponse {

    private Long id;
    /**
     * Код локации — то, чем локация адресуется в URL и в запросах
     * ({@code /chat/location/:code/...}). Уникален в пределах города.
     */
    private String code;
    private String name;
    private String description;
    private String inviteCode;
    private Boolean isPublic;
    private LocationType type;
    private LocalDateTime createdAt;
    private String templateName;
    private String templateImageUrl;
    private Long walletBalance;
    private Integer locationLevel;

    // роль текущего пользователя в этой локации
    private String memberRole;
    private boolean director;
    private String directorName;

    public static LocationResponse from(Location location, LocationUserRole role) {
        LocationResponse dto = new LocationResponse();
        dto.setId(location.getId());
        dto.setName(location.getName());
        dto.setDescription(location.getDescription());
        dto.setInviteCode(location.getInviteCode());
        dto.setIsPublic(location.getIsPublic());
        dto.setCode(location.getCode());
        dto.setType(location.getType());
        dto.setCreatedAt(location.getCreatedAt());
        dto.setTemplateName(location.getTemplate() != null
                ? location.getTemplate().getName() : null);
        dto.setMemberRole(role != null ? role.name() : null);
        setLocationDetails(location, dto);
        return dto;
    }

    /** Создать DTO для локации, к которой у персонажа нет записи участия. */
    public static LocationResponse fromEntity(Location location) {
        LocationResponse dto = new LocationResponse();
        dto.setId(location.getId());
        dto.setName(location.getName());
        dto.setDescription(location.getDescription());
        dto.setCode(location.getCode());
        dto.setType(location.getType());
        dto.setCreatedAt(location.getCreatedAt());
        dto.setMemberRole(null);
        setLocationDetails(location, dto);
        return dto;
    }

    private static void setLocationDetails(Location location, LocationResponse dto) {
        dto.setTemplateImageUrl(location.getTemplate() != null
                ? location.getTemplate().getImageUrl() : null);
        dto.setWalletBalance(location.getWallet().getBalance());
        dto.setLocationLevel(location.getLocationLevel());
    }
}
