package com.platform.chat.domain.city.controller;

import com.platform.chat.domain.city.service.CitySettingsService;
import com.platform.chat.domain.city.dto.CitySettingsDto;
import com.platform.chat.domain.chatUser.service.ChatUserService;
import lombok.RequiredArgsConstructor;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.security.Principal;

/**
 * Админская панель настроек города (выборы мэра, обжалование).
 * Доступ только для персонажей с ролью ADMIN или MODERATOR.
 */
@RestController
@RequestMapping("/api/cities")
@RequiredArgsConstructor
public class CitySettingsController {

    private final CitySettingsService citySettingsService;
    private final ChatUserService chatUserService;

    @GetMapping("/{cityId}/settings")
    public ResponseEntity<CitySettingsDto> getSettings(
            @PathVariable Long cityId,
            Principal principal) {
        if (isNotAdmin(principal)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        return ResponseEntity.ok(citySettingsService.getSettings(cityId));
    }

    @PutMapping("/{cityId}/settings")
    public ResponseEntity<CitySettingsDto> updateSettings(
            @PathVariable Long cityId,
            @Valid @RequestBody CitySettingsDto dto,
            Principal principal) {
        if (isNotAdmin(principal)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        return ResponseEntity.ok(citySettingsService.updateSettings(cityId, dto));
    }

    private boolean isNotAdmin(Principal principal) {
        return principal == null || !chatUserService.isPlatformStaff(principal.getName());
    }
}

