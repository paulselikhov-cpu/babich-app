package com.platform.chat.domain.location.controller;

import com.platform.chat.domain.chatUser.service.ChatUserService;
import com.platform.chat.domain.location.dto.AddRoomRequest;
import com.platform.chat.domain.location.dto.LocationTeam;
import com.platform.chat.domain.location.dto.LocationUsersPagedResponse;
import com.platform.chat.domain.location.dto.CityLocationAdminResponse;
import com.platform.chat.domain.location.dto.LocationXpUpdateRequest;
import com.platform.chat.domain.location.dto.LocationWalletBalanceUpdateRequest;
import com.platform.chat.domain.location.service.LocationService;
import com.platform.chat.domain.location.port.LocationVisitPolicy;
import com.platform.chat.domain.location.dto.LocationResponse;
import com.platform.chat.domain.location.entity.Location;
import com.platform.chat.domain.location.entity.LocationUser;
import com.platform.chat.domain.room.entity.Room;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.security.Principal;
import java.util.List;

/**
 * REST контроллер для локаций.
 * Эндпоинты:
 * GET  /api/locations              — публичные локации
 * GET  /api/locations/my/{characterId} — мои локации
 * POST /api/locations/join/{code}  — вступить по ссылке
 * POST /api/locations/{id}/rooms   — добавить комнату
 * GET  /api/locations/{id}/rooms   — комнаты локации
 * PUT  /api/locations/rooms/{roomId}/history — настройка истории
 */
@RestController
@RequestMapping("/api/locations")
@RequiredArgsConstructor
public class LocationController {

    private final LocationService locationService;
    private final LocationVisitPolicy visits;
    private final ChatUserService chatUserService;

    /**
     * GET /api/locations
     * Список всех публичных локаций.
     * Используется каталогом Angular-клиента.
     */
    @GetMapping
    public List<LocationResponse> getPublicLocations(
            @RequestParam Long characterId,
            Principal principal) {
        chatUserService.assertCharacterOwnedBy(principal.getName(), characterId);
        return locationService.getPublicLocations(characterId);
    }

    /**
     * GET /api/locations/my/{characterId}
     * Локации в которых состоит персонаж.
     * Показываем в боковом меню — "мои локации".
     */
    @GetMapping("/my/{characterId}")
    public List<LocationResponse> getMyLocations(@PathVariable Long characterId, Principal principal) {
        chatUserService.assertCharacterOwnedBy(principal.getName(), characterId);
        return locationService.getMyLocations(characterId);
    }

    /** Системные и пользовательские локации города для таблицы администратора. */
    @GetMapping("/city/{cityId}")
    public ResponseEntity<List<CityLocationAdminResponse>> getCityLocations(
            @PathVariable Long cityId,
            Principal principal) {
        if (isNotAdmin(principal)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        return ResponseEntity.ok(locationService.getCityLocations(cityId));
    }

    /** Изменить XP локации города. Только ADMIN. */
    @PutMapping("/city/{cityId}/{locationId}/xp")
    public ResponseEntity<CityLocationAdminResponse> updateCityLocationXp(
            @PathVariable Long cityId,
            @PathVariable Long locationId,
            @Valid @RequestBody LocationXpUpdateRequest request,
            Principal principal) {
        if (isNotAdmin(principal)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        return ResponseEntity.ok(locationService.updateCityLocationXp(
                cityId,
                locationId,
                request.xpLocation()
        ));
    }

    /** Изменить баланс кошелька локации города. Только ADMIN. */
    @PutMapping("/city/{cityId}/{locationId}/wallet-balance")
    public ResponseEntity<CityLocationAdminResponse> updateCityLocationWalletBalance(
            @PathVariable Long cityId,
            @PathVariable Long locationId,
            @Valid @RequestBody LocationWalletBalanceUpdateRequest request,
            Principal principal) {
        if (isNotAdmin(principal)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        return ResponseEntity.ok(locationService.updateCityLocationWalletBalance(
                cityId,
                locationId,
                request.walletBalance()
        ));
    }

    /**
     * GET /api/locations/{locationId}
     * Локация по id с проверкой доступа текущего персонажа.
     * Используется глубоким переходом по маршруту /chat/location/{locationId}.
     *
     * Доступ: открытая системная → всем жителям города; публичная → всегда;
     * приватная → только для участника (иначе 403).
     * Закрытая системная локация или отсутствующая локация → 404.
     */
    /**
     * GET /api/locations/by-code/{code}
     * Локация по коду с проверкой доступа текущего персонажа.
     * Используется переходом по маршруту /chat/location/{code}.
     *
     * <p>Код уникален в пределах города, поэтому ищем в городе ПЕРСОНАЖА —
     * город берётся из БД по characterId, а не из запроса. В URL города нет,
     * поэтому адресовать локацию чужого города структурно невозможно.</p>
     */
    @GetMapping("/by-code/{code}")
    public LocationResponse getLocationByCode(
            @PathVariable String code,
            @RequestParam Long characterId,
            Principal principal) {
        chatUserService.assertCharacterOwnedBy(principal.getName(), characterId);
        var location = locationService.getLocationForCode(code, characterId);
        visits.requireLocation(characterId, location.getId());
        return location;
    }

    @GetMapping("/{locationId}")
    public LocationResponse getLocationById(
            @PathVariable Long locationId,
            @RequestParam Long characterId,
            Principal principal) {
        chatUserService.assertCharacterOwnedBy(principal.getName(), characterId);
        visits.requireLocation(characterId, locationId);
        return locationService.getLocationForView(locationId, characterId);
    }

    /**
     * POST /api/locations/join/{inviteCode}
     * Вступить в локацию по invite_code из ссылки.
     * Идентификатор персонажа передаётся в query-параметре characterId.
     * Ссылка для приглашения выглядит так:
     * localhost/chat/join/abc123xy
     * где abc123xy = invite_code
     */
    @PostMapping("/join/{inviteCode}")
    public ResponseEntity<LocationUser> joinLocation(
            @PathVariable String inviteCode,
            @RequestParam Long characterId,
            Principal principal) {
        chatUserService.assertCharacterOwnedBy(principal.getName(), characterId);
        LocationUser member = locationService.joinByInviteCode(
                inviteCode,
                characterId
        );
        return ResponseEntity.ok(member);
    }

    @PostMapping("/{locationId:[0-9]+}/join")
    public ResponseEntity<LocationUser> joinPublicLocation(
            @PathVariable Long locationId,
            @RequestParam Long characterId,
            Principal principal) {
        chatUserService.assertCharacterOwnedBy(principal.getName(), characterId);
        return ResponseEntity.ok(locationService.joinPublicLocation(locationId, characterId));
    }

    /**
     * GET /api/locations/{locationId}/rooms
     * Список комнат локации отсортированных по порядку.
     * Вызывается при открытии локации.
     */
    @GetMapping("/{locationId}/rooms")
    public List<Room> getRooms(
            @PathVariable Long locationId,
            @RequestParam Long characterId,
            Principal principal) {
        chatUserService.assertCharacterOwnedBy(principal.getName(), characterId);
        visits.requireLocation(characterId, locationId);
        return locationService.visibleRooms(locationId, characterId);
    }

    /**
     * POST /api/locations/{locationId}/rooms
     * Добавить кастомную комнату в расширяемую локацию.
     * Только для владельца. Стоит Coin.
     * Тело запроса:
     * {
     *   "name": "Гараж",
     *   "description": "Место для машины",
     *   "characterId": 1
     * }
     */
    @PostMapping("/{locationId}/rooms")
    public ResponseEntity<Room> addRoom(
            @PathVariable Long locationId,
            @Valid @RequestBody AddRoomRequest request,
            Principal principal) {
        chatUserService.assertCharacterOwnedBy(principal.getName(), request.getCharacterId());
        Room room = locationService.addCustomRoom(
                locationId,
                request.getCharacterId(),
                request.getName(),
                request.getDescription()
        );
        return ResponseEntity.ok(room);
    }

    @GetMapping("/{locationId}/members")
    public LocationUsersPagedResponse<LocationTeam.Member> members(@PathVariable Long locationId,
            @RequestParam Long characterId, @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "") String q, Principal principal) {
        chatUserService.assertCharacterOwnedBy(principal.getName(), characterId);
        visits.requireLocation(characterId, locationId);
        return locationService.team(locationId, characterId, page, q);
    }

    @PutMapping("/{locationId}/members")
    public ResponseEntity<Void> updateMembers(@PathVariable Long locationId, @RequestParam Long characterId,
            @Valid @RequestBody LocationTeam request, Principal principal) {
        chatUserService.assertCharacterOwnedBy(principal.getName(), characterId);
        visits.requireLocation(characterId, locationId);
        locationService.updateTeam(locationId, characterId, request);
        return ResponseEntity.noContent().build();
    }

    record DirectorChange(String name) {}
    record RoomSettings(java.util.Map<Long, Boolean> privacy, java.util.Map<Long, String> icons) {}

    @PutMapping("/{locationId}/director")
    public ResponseEntity<Void> director(@PathVariable Long locationId, @RequestParam Long characterId,
            @RequestBody DirectorChange request, Principal principal) {
        chatUserService.assertCharacterOwnedBy(principal.getName(), characterId);
        visits.requireLocation(characterId, locationId);
        locationService.setDirector(locationId, characterId, request.name());
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/{locationId}/settings")
    public ResponseEntity<Void> settings(@PathVariable Long locationId, @RequestParam Long characterId,
            @RequestBody RoomSettings request, Principal principal) {
        chatUserService.assertCharacterOwnedBy(principal.getName(), characterId);
        visits.requireLocation(characterId, locationId);
        locationService.configureRooms(locationId, characterId, request.privacy(), request.icons());
        return ResponseEntity.noContent().build();
    }

    /** покинуть локацию */
    @DeleteMapping("/{locationId}/leave")
    public ResponseEntity<Void> leaveLocation(
            @PathVariable Long locationId,
            @RequestParam Long characterId,
            Principal principal) {
        chatUserService.assertCharacterOwnedBy(principal.getName(), characterId);
        locationService.leaveLocation(locationId, characterId);
        return ResponseEntity.ok().build();
    }

    /** удалить локацию (только владелец) */
    @DeleteMapping("/{locationId}")
    public ResponseEntity<Void> deleteLocation(
            @PathVariable Long locationId,
            @RequestParam Long characterId,
            Principal principal) {
        chatUserService.assertCharacterOwnedBy(principal.getName(), characterId);
        locationService.deleteLocation(locationId, characterId);
        return ResponseEntity.ok().build();
    }

    private boolean isNotAdmin(Principal principal) {
        return principal == null || !chatUserService.isAdmin(principal.getName());
    }

    record StaffChange(@jakarta.validation.constraints.NotBlank String name, @jakarta.validation.constraints.NotNull Boolean employed) {}

    @PutMapping("/{locationId}/employee")
    public ResponseEntity<Void> setEmployee(@PathVariable Long locationId, @RequestParam Long characterId,
            @Valid @RequestBody StaffChange change, Principal principal) {
        chatUserService.assertCharacterOwnedBy(principal.getName(), characterId);
        visits.requireLocation(characterId, locationId);
        locationService.setEmployee(locationId, characterId, change.name(), change.employed());
        return ResponseEntity.noContent().build();
    }
}
