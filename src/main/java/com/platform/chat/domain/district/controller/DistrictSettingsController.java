package com.platform.chat.domain.district.controller;

import com.platform.chat.domain.district.service.DistrictSettingsService;
import com.platform.chat.domain.district.dto.DistrictSettingsDto;
import com.platform.chat.domain.chatUser.service.ChatUserService;
import lombok.RequiredArgsConstructor;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.security.Principal;

/**
 * Админская панель настроек района (выборы мэра, обжалование).
 * Доступ только для персонажей с ролью ADMIN или MODERATOR.
 */
@RestController
@RequestMapping("/api/districts")
@RequiredArgsConstructor
public class DistrictSettingsController {

    private final DistrictSettingsService districtSettingsService;
    private final ChatUserService chatUserService;

    @GetMapping("/{districtId}/settings")
    public ResponseEntity<DistrictSettingsDto> getSettings(
            @PathVariable Long districtId,
            Principal principal) {
        if (isNotAdmin(principal)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        return ResponseEntity.ok(districtSettingsService.getSettings(districtId));
    }

    @PutMapping("/{districtId}/settings")
    public ResponseEntity<DistrictSettingsDto> updateSettings(
            @PathVariable Long districtId,
            @Valid @RequestBody DistrictSettingsDto dto,
            Principal principal) {
        if (isNotAdmin(principal)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        return ResponseEntity.ok(districtSettingsService.updateSettings(districtId, dto));
    }

    private boolean isNotAdmin(Principal principal) {
        return principal == null || !chatUserService.isPlatformStaff(principal.getName());
    }
}

