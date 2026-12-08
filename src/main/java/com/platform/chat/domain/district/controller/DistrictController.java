package com.platform.chat.domain.district.controller;

import com.platform.chat.domain.chatUser.entity.ChatUser;
import com.platform.chat.domain.chatUser.service.ChatUserService;
import com.platform.chat.domain.district.dto.DistrictResponse;
import com.platform.chat.domain.district.service.DistrictService;
import com.platform.chat.domain.location.dto.LocationResponse;
import com.platform.chat.domain.district.entity.District;
import com.platform.chat.domain.location.entity.Location;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.security.access.AccessDeniedException;

import java.security.Principal;
import java.util.List;
import java.util.stream.Collectors;

/**
 * API для получения информации о районах и их системных локациях.
 * Согласно концепции, район создаётся автоматически
 * администратором платформы, вмещает жителей и содержит фиксированный
 * набор системных локаций (мэрия, площадь Ленина, полицейский участок и т.д.).
 */
@RestController
@RequestMapping("/api/districts")
@RequiredArgsConstructor
public class DistrictController {

    private final DistrictService districtService;
    private final ChatUserService chatUserService;

    /**
     * Получить список всех районов
     */
    @GetMapping
    public List<DistrictResponse> getAllDistricts(
            @RequestParam(required = false) Long characterId,
            Principal principal) {
        Long visibleDistrictId = characterId == null
                ? null
                : requireCharacter(principal, characterId).getDistrictId();
        List<District> districts = districtService.getAllDistricts();
        return districts.stream()
                .map(district -> DistrictResponse.fromEntity(district, visibleDistrictId))
                .collect(Collectors.toList());
    }

    /**
     * Получить район по ID (со списком его системных локаций)
     */
    @GetMapping("/{id}")
    public DistrictResponse getDistrictById(
            @PathVariable Long id,
            @RequestParam(required = false) Long characterId,
            Principal principal) {
        Long visibleDistrictId = characterId == null
                ? null
                : requireCharacter(principal, characterId).getDistrictId();
        District district = districtService.getDistrictById(id);
        return DistrictResponse.fromEntity(district, visibleDistrictId);
    }

    /**
     * Получить все системные локации конкретного района
     */
    @GetMapping("/{id}/system-locations")
    public List<LocationResponse> getSystemLocations(
            @PathVariable Long id,
            @RequestParam Long characterId,
            Principal principal) {
        ChatUser character = requireCharacter(principal, characterId);
        if (!id.equals(character.getDistrictId())) {
            throw new AccessDeniedException("Доступ к данным другого района запрещён");
        }
        List<Location> locations = districtService.getSystemLocationsByDistrict(id);
        return locations.stream()
                .map(LocationResponse::fromEntity)
                .collect(Collectors.toList());
    }

    private ChatUser requireCharacter(Principal principal, Long characterId) {
        chatUserService.assertCharacterOwnedBy(principal.getName(), characterId);
        return chatUserService.getChatUserById(characterId);
    }
}