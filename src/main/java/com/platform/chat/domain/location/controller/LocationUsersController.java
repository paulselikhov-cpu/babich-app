package com.platform.chat.domain.location.controller;

import com.platform.chat.domain.chatUser.service.ChatUserService;
import com.platform.chat.domain.location.dto.LocationUserResponse;
import com.platform.chat.domain.location.dto.LocationUsersPagedResponse;
import com.platform.chat.domain.location.service.LocationService;
import com.platform.chat.domain.location.service.LocationUsersService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.security.Principal;

/**
 * Состав пользовательской локации — под ресурсом {@code /api/location-users}.
 *
 * <p>Состояние комнат (непрочитанное и присутствие) здесь больше не раздаётся:
 * эти ручки переехали в слайс-владелец данных
 * ({@code chat.engines.chatRoom.controller.RoomStateController}) и живут под
 * тем же URL-префиксом, поэтому контракт с фронтом не менялся.</p>
 */
@RestController
@RequestMapping("/api/location-users")
@RequiredArgsConstructor
public class LocationUsersController {

    private final LocationUsersService locationUsersService;
    private final LocationService locationService;
    private final ChatUserService chatUserService;

    @GetMapping("/{locationId}/users")
    public LocationUsersPagedResponse<LocationUserResponse> getLocationUsers(
            @PathVariable Long locationId,
            @RequestParam(required = false) String query,
            @RequestParam(required = false, defaultValue = "all") String filter,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "30") int size,
            @RequestParam Long characterId,
            Principal principal
    ) {
        chatUserService.assertCharacterOwnedBy(principal.getName(), characterId);
        var location = locationService.getLocationForView(locationId, characterId);
        if (location.getMemberRole() == null) {
            throw new org.springframework.security.access.AccessDeniedException("Список доступен только участникам");
        }
        return locationUsersService.getLocationUsers(locationId, query, filter, page, size);
    }

}