package com.platform.chat.domain.location.controller;

import com.platform.chat.domain.chatUser.service.ChatUserService;
import com.platform.chat.domain.location.dto.AddRoomRequest;
import com.platform.chat.domain.location.dto.CreateLocationRequest;
import com.platform.chat.domain.location.dto.DistrictLocationAdminResponse;
import com.platform.chat.domain.location.dto.LocationXpUpdateRequest;
import com.platform.chat.domain.location.dto.LocationWalletBalanceUpdateRequest;
import com.platform.chat.domain.location.service.LocationService;
import com.platform.chat.domain.location.dto.LocationResponse;
import com.platform.chat.domain.location.entity.Location;
import com.platform.chat.domain.location.entity.LocationUser;
import com.platform.chat.domain.room.entity.Room;
import com.platform.chat.domain.room.service.RoomService;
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
 * POST /api/locations              — создать локацию
 * POST /api/locations/join/{code}  — вступить по ссылке
 * POST /api/locations/{id}/rooms   — добавить комнату
 * GET  /api/locations/{id}/rooms   — комнаты локации
 * PUT  /api/locations/rooms/{roomId}/history — настройка истории
 * POST /api/locations/{id}/moderator — назначить модератора
 */
@RestController
@RequestMapping("/api/locations")
@RequiredArgsConstructor
public class LocationController {

    private final LocationService locationService;
    private final RoomService roomService;
    private final ChatUserService chatUserService;

    /**
     * GET /api/locations
     * Список всех публичных локаций.
     * Показываем на главной странице чата.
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

    /** Системные и пользовательские локации района для таблицы администратора. */
    @GetMapping("/district/{districtId}")
    public ResponseEntity<List<DistrictLocationAdminResponse>> getDistrictLocations(
            @PathVariable Long districtId,
            Principal principal) {
        if (isNotAdmin(principal)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        return ResponseEntity.ok(locationService.getDistrictLocations(districtId));
    }

    /** Изменить XP локации района. Только ADMIN. */
    @PutMapping("/district/{districtId}/{locationId}/xp")
    public ResponseEntity<DistrictLocationAdminResponse> updateDistrictLocationXp(
            @PathVariable Long districtId,
            @PathVariable Long locationId,
            @Valid @RequestBody LocationXpUpdateRequest request,
            Principal principal) {
        if (isNotAdmin(principal)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        return ResponseEntity.ok(locationService.updateDistrictLocationXp(
                districtId,
                locationId,
                request.xpLocation()
        ));
    }

    /** Изменить баланс кошелька локации района. Только ADMIN. */
    @PutMapping("/district/{districtId}/{locationId}/wallet-balance")
    public ResponseEntity<DistrictLocationAdminResponse> updateDistrictLocationWalletBalance(
            @PathVariable Long districtId,
            @PathVariable Long locationId,
            @Valid @RequestBody LocationWalletBalanceUpdateRequest request,
            Principal principal) {
        if (isNotAdmin(principal)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        return ResponseEntity.ok(locationService.updateDistrictLocationWalletBalance(
                districtId,
                locationId,
                request.walletBalance()
        ));
    }

    /**
     * GET /api/locations/{locationId}
     * Локация по id с проверкой доступа текущего персонажа.
     * Используется глубоким переходом по маршруту /chat/location/{locationId}.
     *
     * Доступ: открытая системная → всем жителям района; публичная → всегда;
     * приватная → только для участника (иначе 403).
     * Закрытая системная локация или отсутствующая локация → 404.
     */
    /**
     * GET /api/locations/by-code/{code}
     * Локация по коду с проверкой доступа текущего персонажа.
     * Используется переходом по маршруту /chat/location/{code}.
     *
     * <p>Код уникален в пределах района, поэтому ищем в районе ПЕРСОНАЖА —
     * район берётся из БД по characterId, а не из запроса. В URL района нет,
     * поэтому адресовать локацию чужого района структурно невозможно.</p>
     */
    @GetMapping("/by-code/{code}")
    public LocationResponse getLocationByCode(
            @PathVariable String code,
            @RequestParam Long characterId,
            Principal principal) {
        chatUserService.assertCharacterOwnedBy(principal.getName(), characterId);
        return locationService.getLocationForCode(code, characterId);
    }

    @GetMapping("/{locationId}")
    public LocationResponse getLocationById(
            @PathVariable Long locationId,
            @RequestParam Long characterId,
            Principal principal) {
        chatUserService.assertCharacterOwnedBy(principal.getName(), characterId);
        return locationService.getLocationForView(locationId, characterId);
    }

    /**
     * POST /api/locations
     * Создать новую локацию из шаблона.
     * Тело запроса:
     * {
     *   "templateId": 1,
     *   "code": "IVAN_KVARTIRA",
     *   "name": "Квартира Ивана",
     *   "description": "Уютная хрущевка",
     *   "isPublic": true,
     *   "characterId": 1
     * }
     */
    @PostMapping
    public ResponseEntity<Location> createLocation(
            @Valid @RequestBody CreateLocationRequest request,
            Principal principal) {
        chatUserService.assertCharacterOwnedBy(principal.getName(), request.getCharacterId());
        Location location = locationService.createLocation(
                request.getTemplateId(),
                request.getCharacterId(),
                request.getCode(),
                request.getName(),
                request.getDescription(),
                request.getIsPublic()
        );
        return ResponseEntity.ok(location);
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
        locationService.assertLocationAccessible(locationId, characterId);
        return roomService.getRoomsByLocation(locationId);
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

    /**
     * POST /api/locations/{locationId}/moderator/{targetCharacterId}
     * Назначить модератора ("прописать") в локации.
     * Только для владельца.
     *
     * @param ownerId — id персонажа который назначает (владелец)
     * @param targetCharacterId — id персонажа которого назначают
     */
    @PostMapping("/{locationId}/moderator/{targetCharacterId}")
    public ResponseEntity<LocationUser> appointModerator(
            @PathVariable Long locationId,
            @PathVariable Long targetCharacterId,
            @RequestParam Long ownerId,
            Principal principal) {
        chatUserService.assertCharacterOwnedBy(principal.getName(), ownerId);
        LocationUser member = locationService.appointModerator(
                locationId,
                ownerId,
                targetCharacterId
        );
        return ResponseEntity.ok(member);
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
}
