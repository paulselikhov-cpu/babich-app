package com.platform.chat.domain.city.controller;

import com.platform.chat.domain.chatUser.entity.ChatUser;
import com.platform.chat.domain.chatUser.service.ChatUserService;
import com.platform.chat.domain.city.dto.CityResponse;
import com.platform.chat.domain.city.service.CityService;
import com.platform.chat.domain.location.dto.LocationResponse;
import com.platform.chat.domain.city.entity.City;
import com.platform.chat.domain.location.entity.Location;
import com.platform.chat.domain.location.service.LocationService;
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
 * API для получения информации о городах и их системных локациях.
 * Согласно концепции, город создаётся автоматически
 * администратором платформы, вмещает жителей и содержит фиксированный
 * набор системных локаций (мэрия, площадь Ленина, полицейский участок и т.д.).
 */
@RestController
@RequestMapping("/api/cities")
@RequiredArgsConstructor
public class CityController {

    private final CityService cityService;
    private final ChatUserService chatUserService;
    private final LocationService locationService;

    /**
     * Получить список всех городов
     */
    @GetMapping
    public List<CityResponse> getAllCities(
            @RequestParam(required = false) Long characterId,
            Principal principal) {
        Long visibleCityId = characterId == null
                ? null
                : requireCharacter(principal, characterId).getCityId();
        List<City> cities = cityService.getAllCities();
        return cities.stream()
                .map(city -> CityResponse.fromEntity(city, visibleCityId))
                .collect(Collectors.toList());
    }

    /**
     * Получить город по ID (со списком его системных локаций)
     */
    @GetMapping("/{id}")
    public CityResponse getCityById(
            @PathVariable Long id,
            @RequestParam(required = false) Long characterId,
            Principal principal) {
        Long visibleCityId = characterId == null
                ? null
                : requireCharacter(principal, characterId).getCityId();
        City city = cityService.getCityById(id);
        return CityResponse.fromEntity(city, visibleCityId);
    }

    /**
     * Получить все системные локации конкретного города
     */
    @GetMapping("/{id}/system-locations")
    public List<LocationResponse> getSystemLocations(
            @PathVariable Long id,
            @RequestParam Long characterId,
            Principal principal) {
        ChatUser character = requireCharacter(principal, characterId);
        if (!id.equals(character.getCityId())) {
            throw new AccessDeniedException("Доступ к данным другого города запрещён");
        }
        List<Location> locations = cityService.getSystemLocationsByCity(id);
        var visible = locationService.findAccessibleLocations(characterId, locations.stream().map(Location::getId).toList());
        return visible.stream()
                .map(LocationResponse::fromEntity)
                .collect(Collectors.toList());
    }

    private ChatUser requireCharacter(Principal principal, Long characterId) {
        chatUserService.assertCharacterOwnedBy(principal.getName(), characterId);
        return chatUserService.getChatUserById(characterId);
    }
}