package com.platform.chat.domain.location.service;

import com.platform.chat.domain.chatUser.entity.ChatUser;
import com.platform.chat.domain.city.entity.City;
import com.platform.chat.domain.location.dto.LocationResponse;
import com.platform.chat.domain.location.dto.LocationTeam;
import com.platform.chat.domain.location.dto.LocationUsersPagedResponse;
import org.springframework.data.domain.PageRequest;
import com.platform.chat.domain.location.dto.CityLocationAdminResponse;
import com.platform.chat.domain.location.enums.LocationType;
import com.platform.chat.domain.location.enums.SystemLocationCode;
import com.platform.chat.domain.location.enums.LocationUserRole;
import com.platform.chat.domain.chatUser.repository.ChatUserRepository;
import com.platform.chat.domain.city.repository.CityRepository;
import com.platform.chat.domain.city.service.CityMapChanges;
import com.platform.chat.domain.location.entity.Location;
import com.platform.chat.domain.location.entity.LocationTemplate;
import com.platform.chat.domain.location.entity.LocationUser;
import com.platform.chat.domain.location.exception.LocationNotFoundException;
import com.platform.chat.domain.location.repository.LocationUserRepository;
import com.platform.chat.domain.location.repository.LocationRepository;
import com.platform.chat.domain.location.repository.LocationTemplateRepository;
import com.platform.chat.domain.wallet.port.WalletCorrectionPort;
import com.platform.chat.domain.wallet.repository.WalletRepository;
import com.platform.chat.domain.location.port.LocationPaymentPort;
import com.platform.chat.domain.location.port.LocationDebtPolicy;
import com.platform.chat.domain.location.port.LocationVisitPolicy;
import com.platform.chat.domain.room.entity.Room;
import com.platform.chat.domain.room.port.RoomContentCleaner;
import com.platform.chat.domain.room.repository.RoomReadStatusRepository;
import com.platform.chat.domain.room.repository.RoomRepository;
import com.platform.chat.domain.wallet.entity.Wallet;
import com.platform.chat.domain.worldMap.MapLayoutCatalog;
import com.platform.chat.domain.worldMap.Building;
import com.platform.chat.domain.worldMap.BuildingRepository;
import com.platform.chat.domain.worldMap.BuildingService;
import com.platform.chat.domain.worldMap.Place;
import com.platform.chat.domain.worldMap.PlaceRepository;
import com.platform.chat.domain.worldMap.Unit;
import com.platform.chat.domain.worldMap.UnitRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.http.HttpStatus;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Сервис общей модели локаций и операций с пользовательскими локациями.
 * Системные локации задаются начальными данными, пользовательские создаются из шаблона.
 *
 * Основные сценарии:
 * 1. Пользователь выбирает шаблон → создаём локацию с базовыми комнатами
 * 2. Пользователь делится ссылкой → другой вступает по invite_code
 * 3. Владелец управляет локацией — добавляет комнаты, делегирует управление бизнесом
 */
@Service
@RequiredArgsConstructor
public class LocationService {

    private final LocationRoles roles;
    private final LocationRepository locationRepository;
    private final LocationTemplateRepository locationTemplateRepository;
    private final LocationUserRepository locationUserRepository;
    private final RoomReadStatusRepository roomReadStatusRepository;
    private final RoomRepository roomRepository;
    private final RoomContentCleaner roomContentCleaner;
    private final ChatUserRepository chatUserRepository;
    private final CityRepository cityRepository;
    private final LocationPaymentPort locationPaymentPort;
    private final LocationDebtPolicy debts;
    private final WalletCorrectionPort walletCorrection;
    private final WalletRepository wallets;
    private final PlaceRepository placeRepository;
    private final MapLayoutCatalog mapLayout;
    private final BuildingRepository buildingRepository;
    private final BuildingService buildingService;
    private final UnitRepository unitRepository;
    private final ApplicationEventPublisher events;
    private final CityMapChanges mapChanges;

    /**
     * Получить все публичные пользовательские локации.
     * Показываем в общем списке — "найти локацию".
     */
    @Transactional(readOnly = true)
    public List<LocationResponse> getPublicLocations(Long characterId) {
        ChatUser character = requireCharacter(characterId);
        return locationRepository.findByCityIdAndIsPublicTrue(character.getCityId()).stream()
                .filter(location -> location.getType() != LocationType.SYSTEM)
                .map(location -> resolveForView(location, characterId))
                .toList();
    }

    /** Все системные и пользовательские локации города для администрирования. */
    @Transactional(readOnly = true)
    public List<CityLocationAdminResponse> getCityLocations(Long cityId) {
        return locationRepository.findByCityIdOrderByIdAsc(cityId).stream()
                .map(CityLocationAdminResponse::from)
                .toList();
    }

    /** Изменить баланс кошелька локации города под блокировкой кошелька. */
    @Transactional
    public CityLocationAdminResponse updateCityLocationWalletBalance(
            Long cityId,
            Long locationId,
            Long walletBalance) {
        Location location = locationRepository.findById(locationId)
                .orElseThrow(() -> new LocationNotFoundException(locationId));
        if (!Objects.equals(location.getCity().getId(), cityId)) {
            throw new LocationNotFoundException(locationId);
        }

        walletCorrection.setBalance(cityId, location.getWallet().getId(), locationId, walletBalance);
        return CityLocationAdminResponse.from(location);
    }

    /**
     * Получить локации пользователя с его ролью в каждой.
     * В системных локациях регистрация обозначает сотрудника.
     * Сами публичные системные локации фронт берёт из /api/cities (не зависят от членства).
     */
    @Transactional(readOnly = true)
    public List<LocationResponse> getMyLocations(Long characterId) {
        ChatUser character = requireCharacter(characterId);
        List<LocationUser> memberships = locationUserRepository
                .findByCharacterId(characterId);

        return memberships.stream()
                .filter(member -> Objects.equals(
                        member.getLocation().getCity().getId(), character.getCityId()))
                .filter(member -> member.getLocation().getType() != LocationType.SYSTEM
                        || member.getLocation().isOpen())
                .map(member -> member.getLocation().getType() != LocationType.DEFAULT
                        ? resolveForView(member.getLocation(), characterId)
                        : LocationResponse.from(member.getLocation(), member.getRole()))
                .collect(java.util.stream.Collectors.toList());
    }

    /**
     * Получить локацию по id с учётом прав доступа текущего персонажа.
     * Используется глубоким переходом по маршруту /chat/location/{id}.
     *
     * Правила доступа:
     * - открытая системная локация — доступ всем жителям города;
     * - публичная локация (isPublic) — доступ всегда;
     * - приватная локация (не public) — только для участника (LocationUser),
     *   иначе AccessDeniedException → 403;
     * - закрытая системная локация не доступна для просмотра и считается не найденной.
     *
     * @return LocationResponse с ролью текущего персонажа в этой локации
     * @throws LocationNotFoundException если локации нет или системная локация закрыта → 404
     * @throws AccessDeniedException     если приватная и персонаж не member → 403
     */
    /**
     * Получить локацию по коду ВНУТРИ Города ПЕРСОНАЖА.
     *
     * <p>Основная точка входа для фронта: маршрут {@code /chat/location/:code/...}
     * адресует локацию кодом, а не числовым id.</p>
     *
     * <p>Город берётся у персонажа, а не из запроса: код уникален только внутри
     * города (город = «сервер»), поэтому подставив чужой город в параметр,
     * нельзя было бы адресовать чужую локацию. Здесь это сделано структурно —
     * в URL города нет вообще.</p>
     *
     * @throws LocationNotFoundException если в городе нет локации с таким кодом или она закрыта → 404
     * @throws AccessDeniedException     если приватная и персонаж не участник → 403
     */
    @Transactional(readOnly = true)
    public LocationResponse getLocationForCode(String code, Long characterId) {
        ChatUser character = chatUserRepository.findById(characterId)
                .orElseThrow(() -> new RuntimeException("Персонаж не найден: " + characterId));

        Location location = locationRepository
                .findByCityIdAndCode(character.getCityId(), code)
                .orElseThrow(() -> new LocationNotFoundException(code));

        requireOpenSystemLocation(location);
        return resolveForView(location, characterId);
    }

    @Transactional(readOnly = true)
    public LocationResponse getLocationForView(Long locationId, Long characterId) {
        Location location = locationRepository.findById(locationId)
                .orElseThrow(() -> new LocationNotFoundException(locationId));
        assertSameCity(location, requireCharacter(characterId));
        requireOpenSystemLocation(location);
        return resolveForView(location, characterId);
    }

    @Transactional(readOnly = true)
    public void assertLocationAccessible(Long locationId, Long characterId) {
        accessibleLocation(locationId, characterId);
    }

    private Location accessibleLocation(Long locationId, Long characterId) {
        Location location = locationRepository.findById(locationId)
                .orElseThrow(() -> new LocationNotFoundException(locationId));
        ChatUser character = requireCharacter(characterId);
        assertSameCity(location, character);
        requireOpenSystemLocation(location);
        if (requiresMembership(location)
                && locationUserRepository.findByLocationIdAndCharacterId(locationId, characterId).isEmpty()) {
            throw new AccessDeniedException("Доступ к приватной локации запрещён");
        }
        return location;
    }

    public boolean requiresMembership(Location location) {
        return location.getType() == LocationType.DEFAULT && Boolean.FALSE.equals(location.getIsPublic());
    }

    public boolean hasAccess(Location location, Long characterId, Long cityId) {
        return cityId.equals(location.getCity().getId())
                && (location.getType() != LocationType.SYSTEM || location.isOpen())
                && (!requiresMembership(location)
                    || locationUserRepository.findByLocationIdAndCharacterId(location.getId(), characterId).isPresent());
    }

    @Transactional(readOnly = true)
    public void assertRoomAccessible(Long roomId, Long characterId) {
        Room room = roomRepository.findById(roomId)
                .orElseThrow(() -> new IllegalArgumentException("Комната не найдена: " + roomId));
        assertRoomAccess(room, characterId);
    }

    @Transactional(readOnly = true)
    public void assertRoomBelongsToLocation(Long roomId, Long locationId, Long characterId) {
        Room room = roomRepository.findById(roomId)
                .orElseThrow(() -> new IllegalArgumentException("Комната не найдена: " + roomId));
        if (!Objects.equals(room.getLocation().getId(), locationId)) {
            throw new AccessDeniedException("Комната не принадлежит указанной локации");
        }
        assertRoomAccess(room, characterId);
    }

    private void assertRoomAccess(Room room, Long characterId) {
        Location location = room.getLocation();
        assertLocationAccessible(location.getId(), characterId);
        if (room.getIsPrivate() && roles.role(location, characterId) == null) {
            throw new AccessDeniedException("Комната доступна только участникам локации");
        }
    }

    @Transactional(readOnly = true)
    public List<Room> visibleRooms(Long locationId, Long characterId) {
        Location location = accessibleLocation(locationId, characterId);
        var rooms = roomRepository.findByLocationIdOrderByOrderIndex(locationId);
        if (roles.role(location, characterId) != null) return rooms;
        return rooms.stream().filter(Room::getIsPublic).toList();
    }

    private Location lockManaged(Long locationId, Long actorId) {
        Location location = locationRepository.lockById(locationId)
                .orElseThrow(() -> new LocationNotFoundException(locationId));
        assertSameCity(location, requireCharacter(actorId));
        requireOpenSystemLocation(location);
        return location;
    }

    private Location lockWorkplace(Long locationId, Long actorId) {
        Location location = lockManaged(locationId, actorId);
        if (location.getType() == LocationType.DEFAULT) throw new AccessDeniedException("Недоступно для жилья");
        return location;
    }

    private ChatUser byName(Location location, String name) {
        return chatUserRepository.findByCityIdAndCharacterName(location.getCity().getId(), name.strip())
                .orElseThrow(() -> new IllegalArgumentException("Персонаж не найден в городе"));
    }

    @Transactional(readOnly = true)
    public LocationUsersPagedResponse<LocationTeam.Member> team(Long locationId, Long actorId, int page, String search) {
        Location location = accessibleLocation(locationId, actorId);
        if (roles.role(location, actorId) == null) {
            throw new AccessDeniedException("Только для участников локации");
        }
        var rows = locationUserRepository.team(locationId, search.strip(), PageRequest.of(page, 40));
        var items = rows.stream().map(row -> new LocationTeam.Member(row.getCharacter().getId(),
                row.getCharacter().getCharacterName(), row.getRole())).toList();
        return new LocationUsersPagedResponse<>(items, rows.hasNext());
    }

    @Transactional
    public void updateTeam(Long locationId, Long actorId, LocationTeam request) {
        Location location = lockWorkplace(locationId, actorId);
        roles.updateTeam(location, actorId, request, name -> byName(location, name));
    }

    @Transactional
    public void addMember(Long locationId, Long actorId, ChatUser target) {
        Location location = lockManaged(locationId, actorId);
        assertSameCity(location, target);
        if (location.getType() == LocationType.DEFAULT) {
            if (roles.role(location, actorId) != LocationUserRole.OWNER) {
                throw new AccessDeniedException("Только владелец добавляет жильцов");
            }
            findOrCreateMembership(location, target);
        } else {
            if (!roles.isDirector(location, actorId)) {
                throw new AccessDeniedException("Только действующий директор добавляет сотрудников");
            }
            var current = roles.role(location, target.getId());
            if (current == null) roles.grant(location, target, LocationUserRole.EMPLOYEE);
        }
    }

    @Transactional
    public void setDirector(Long locationId, Long actorId, String name) {
        Location location = lockWorkplace(locationId, actorId);
        roles.delegateTo(location, actorId, name == null ? null : byName(location, name));
    }

    @Transactional
    public void setEmployee(Long locationId, Long actorId, String name, boolean employed) {
        Location location = lockWorkplace(locationId, actorId);
        if (!roles.isDirector(location, actorId)) throw new AccessDeniedException("Только для директора");
        ChatUser target = byName(location, name);
        var current = locationUserRepository.findByLocationIdAndCharacterId(locationId, target.getId());
        if (current.isPresent() && current.get().getRole() != LocationUserRole.EMPLOYEE) {
            throw new IllegalArgumentException("Нельзя изменить должность владельца или директора");
        }
        if (employed) roles.grant(location, target, LocationUserRole.EMPLOYEE);
        else current.ifPresent(member -> roles.revoke(location, member));
    }

    @Transactional
    public void configureRooms(Long locationId, Long actorId, Map<Long, Boolean> privacy) {
        configureRooms(locationId, actorId, privacy, null);
    }

    private static final java.util.Set<String> ROOM_ICONS = java.util.Set.of(
            "chat", "home", "sofa", "coffee", "cake", "pizza", "music", "mic",
            "game", "dice", "movie", "camera", "book", "laptop", "bulb", "heart",
            "crown", "gift", "moon", "plant", "bath", "broom", "tools", "bolt");

    @Transactional
    public void configureRooms(Long locationId, Long actorId, Map<Long, Boolean> privacy, Map<Long, String> icons) {
        Location location = lockManaged(locationId, actorId);
        if (!roles.isDirector(location, actorId) && roles.role(location, actorId) != LocationUserRole.OWNER) {
            throw new AccessDeniedException("Настройки доступны владельцу и директору");
        }
        var rooms = roomRepository.findByLocationIdOrderByOrderIndex(locationId);
        if (privacy == null || privacy.size() != rooms.size()
                || rooms.stream().anyMatch(room -> privacy.get(room.getId()) == null)) {
            throw new IllegalArgumentException("Укажите доступ для каждой комнаты");
        }
        if (icons != null && (!privacy.keySet().containsAll(icons.keySet())
                || icons.values().stream().anyMatch(key -> key != null && !ROOM_ICONS.contains(key)))) {
            throw new IllegalArgumentException("Неизвестная комната или иконка");
        }
        for (Room room : rooms) {
            if (icons != null && icons.containsKey(room.getId())) room.setIconKey(icons.get(room.getId()));
            boolean hidden = privacy.get(room.getId());
            if (hidden && room.getIsPublic()) events.publishEvent(new LocationVisitPolicy.RoomClosed(locationId, room.getId()));
            room.setIsPrivate(hidden);
        }
    }

    @Transactional(readOnly = true)
    public Long getLocationCityId(Long locationId) {
        return locationRepository.findById(locationId)
                .map(location -> location.getCity().getId())
                .orElseThrow(() -> new LocationNotFoundException(locationId));
    }

    @Transactional(readOnly = true)
    public Long getRoomCityId(Long roomId) {
        return roomRepository.findById(roomId)
                .map(room -> room.getLocation().getCity().getId())
                .orElseThrow(() -> new IllegalArgumentException("Комната не найдена: " + roomId));
    }

    @Transactional(readOnly = true)
    public void assertSystemLocationOpen(Long locationId) {
        locationRepository.findById(locationId).ifPresent(this::requireOpenSystemLocation);
    }

    @Transactional(readOnly = true)
    public List<Long> restrictLocationIdsToCharacter(Long characterId, List<Long> locationIds) {
        var allowed = findAccessibleLocations(characterId, locationIds).stream().map(Location::getId).collect(Collectors.toSet());
        return locationIds.stream().filter(allowed::contains).toList();
    }

    @Transactional(readOnly = true)
    public List<Location> findAccessibleLocations(Long characterId, List<Long> locationIds) {
        if (locationIds.isEmpty()) return List.of();
        ChatUser character = requireCharacter(characterId);
        var candidates = locationRepository.findAllById(locationIds).stream()
                .filter(location -> Objects.equals(
                        location.getCity().getId(), character.getCityId()))
                .filter(location -> location.getType() != LocationType.SYSTEM || location.isOpen())
                .toList();
        var privateIds = candidates.stream().filter(this::requiresMembership).map(Location::getId).toList();
        var memberships = privateIds.isEmpty() ? Set.<Long>of()
                : Set.copyOf(locationUserRepository.findMatchingLocationIds(characterId, privateIds));
        return candidates.stream()
                .filter(location -> !requiresMembership(location) || memberships.contains(location.getId()))
                .toList();
    }

    @Transactional(readOnly = true)
    public void assertRoomLocationOpen(Long roomId) {
        roomRepository.findById(roomId)
                .map(Room::getLocation)
                .ifPresent(this::requireOpenSystemLocation);
    }

    private void requireOpenSystemLocation(Location location) {
        if (location.getType() == LocationType.SYSTEM && !location.isOpen()) {
            throw new LocationNotFoundException(location.getCode());
        }
    }

    /**
     * Проверка доступа и сбор DTO. Системная локация доступна всем жителям города,
     * публичная — всем, приватная — только участникам.
     */
    private LocationResponse resolveForView(Location location, Long characterId) {
        ChatUser character = requireCharacter(characterId);
        assertSameCity(location, character);

        if (location.getType() != LocationType.DEFAULT) {
            var role = roles.role(location, characterId);
            if (role == null && requiresMembership(location)) throw new AccessDeniedException("Нет доступа к локации");
            var dto = role == null ? LocationResponse.fromEntity(location) : LocationResponse.from(location, role);
            if (role == LocationUserRole.OWNER || role == LocationUserRole.DIRECTOR) {
                var delegate = roles.delegate(location);
                dto.setDirector(role == LocationUserRole.DIRECTOR || delegate.isEmpty());
                dto.setDirectorName(delegate.map(m -> m.getCharacter().getCharacterName()).orElse(character.getCharacterName()));
            }
            return dto;
        }

        // публичная локация — доступ всем
        if (!Boolean.FALSE.equals(location.getIsPublic())) {
            Optional<LocationUser> membership = locationUserRepository
                    .findByLocationIdAndCharacterId(location.getId(), characterId);
            return membership
                    .map(member -> LocationResponse.from(location, member.getRole()))
                    .orElseGet(() -> LocationResponse.fromEntity(location));
        }

        // приватная локация — только для участника
        LocationUser member = locationUserRepository
                .findByLocationIdAndCharacterId(location.getId(), characterId)
                .orElseThrow(() -> new AccessDeniedException(
                        "Доступ к локации запрещён: вы не являетесь участником"));

        return LocationResponse.from(location, member.getRole());
    }

    private ChatUser requireCharacter(Long characterId) {
        return chatUserRepository.findById(characterId)
                .orElseThrow(() -> new AccessDeniedException("Персонаж не найден"));
    }

    private void assertSameCity(Location location, ChatUser character) {
        if (!Objects.equals(location.getCity().getId(), character.getCityId())) {
            throw new AccessDeniedException("Доступ к данным другого города запрещён");
        }
    }

    /**
     * Получить локации которыми владеет персонаж.
     * Показываем в профиле — "мои созданные локации".
     */
    public List<Location> getOwnedLocations(Long ownerId) {
        return locationRepository.findByOwnerIdAndTypeNot(ownerId, LocationType.SYSTEM);
    }

    /**
     * Создать новую локацию из шаблона.
     *
     * Что происходит при создании:
     * 1. Проверяем что шаблон существует
     * 2. Если шаблон платный — проверяем баланс Coin персонажа
     * 3. Создаём локацию
     * 4. Генерируем уникальный invite_code
     * 5. Копируем базовые комнаты из шаблона
     * 6. Добавляем создателя как OWNER в location_users
     *
     * @Transactional — всё создаётся за одну транзакцию.
     * Если что-то упало — откатываем всё назад.
     */
    @Transactional
    public Location createPurchasedLocation(Long templateId,
                                   Long characterId,
                                   Long placeId,
                                   Unit unit,
                                   String code,
                                   String name,
                                   String description,
                                   Boolean isPublic,
                                   LocationType type, java.util.Map<Long, String> roomCodes, long agreedPrice) {
        return createLocation(new Creation(templateId, characterId, code, name, description, isPublic, type, roomCodes, agreedPrice),
                placeId, unit);
    }

    @Transactional
    public Location createDevelopmentHome(Long templateId, Long characterId, String code, String description) {
        ChatUser character = requireCharacter(characterId);
        Place place = placeRepository.findByCityIdAndLayoutKey(character.getCityId(), mapLayout.layout().homeKey())
                .orElseThrow(() -> new IllegalStateException("Development home plot is missing"));
        place = placeRepository.lockInCity(place.getId(), character.getCityId()).orElseThrow();
        var existing = locationRepository.findByCityIdAndCode(character.getCityId(), code);
        if (existing.isPresent()) return existing.get();
        if (buildingRepository.findByPlaceId(place.getId()).isPresent()) {
            var unit = unitRepository.findByPlaceIdAndNumber(place.getId(), 1)
                    .orElseThrow(() -> new IllegalStateException("Development home unit is missing"));
            return createLocation(new Creation(templateId, characterId, code, code, description, false, LocationType.DEFAULT),
                    place.getId(), unit);
        }
        List<Unit> slots = buildingService.createDirectory(place, characterId, 9, 6, true);
        return createLocation(new Creation(templateId, characterId, code, code, description, false, LocationType.DEFAULT),
                place.getId(), slots.get(0));
    }

    @Transactional
    public void createDevelopmentNeighbor(Long templateId, Long characterId) {
        ChatUser character = requireCharacter(characterId);
        String code = "AURORA_NEIGHBOR";
        if (locationRepository.existsByCityIdAndCode(character.getCityId(), code)) return;
        Place place = placeRepository.findByCityIdAndLayoutKey(character.getCityId(), mapLayout.layout().homeKey())
                .orElseThrow(() -> new IllegalStateException("Development house plot is missing"));
        var unit = unitRepository.findByPlaceIdAndNumber(place.getId(), 2)
                .orElseThrow(() -> new IllegalStateException("Development neighbor unit is missing"));
        createLocation(new Creation(templateId, characterId, code, "Квартира Лены", null, false, LocationType.DEFAULT),
                place.getId(), unit);
    }

    private record Creation(Long templateId, Long characterId, String code, String name, String description,
                            Boolean isPublic, LocationType type, java.util.Map<Long, String> roomCodes, Long agreedPrice) {
        Creation(Long templateId, Long characterId, String code, String name, String description,
                 Boolean isPublic, LocationType type) {
            this(templateId, characterId, code, name, description, isPublic, type, null, null);
        }
    }

    public record LocationCreated(Location location) {}

    private Location createLocation(Creation request, Long placeId, Unit reservedUnit) {
        Long templateId = request.templateId();
        Long characterId = request.characterId();
        // шаг 1: получаем шаблон
        LocationTemplate template = locationTemplateRepository.findById(templateId)
                .orElseThrow(() -> new RuntimeException(
                        "Шаблон не найден: " + templateId
                ));

        // шаг 2: получаем персонажа
        ChatUser character = chatUserRepository.findById(characterId)
                .orElseThrow(() -> new RuntimeException(
                        "Персонаж не найден: " + characterId
                ));

        // шаг 3: если шаблон платный — проверяем баланс
        long price = request.agreedPrice() == null ? template.getPriceCoin() : request.agreedPrice();
        if (price > 0) {
            if (character.getWallet().getBalance() < price) {
                throw new RuntimeException(
                        "Недостаточно Coin. Нужно: " + price +
                                ", есть: " + character.getWallet().getBalance()
                );
            }
        }

        // шаг 4: получаем дефолтный город (персонаж всегда живёт в каком-то городе)
        City city = cityRepository.findById(character.getCityId())
                .orElseThrow(() -> new RuntimeException(
                        "Город персонажа не найден: " + character.getCityId()
                ));
        Place place = placeRepository.lockInCity(placeId, city.getId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Участок не найден"));
        var plot = mapLayout.plot(place.getLayoutKey());
        if (plot == null || plot.reservedForSystem() || mapLayout.minimumLevel(plot) > locationRepository.cityHallLevel(city.getId()) || (reservedUnit == null
                && (plot.building() != null || buildingRepository.findByPlaceId(placeId).isPresent()
                        || locationRepository.existsByPlaceId(placeId)))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Участок недоступен");
        }

        String normalizedCode = normalizeLocationCode(request.code());

        if (SystemLocationCode.isReserved(normalizedCode)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Код «" + normalizedCode + "» зарезервирован за системной локацией"
            );
        }
        if (locationRepository.existsByCityIdAndCode(city.getId(), normalizedCode)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Код «" + normalizedCode + "» уже занят в этом городе"
            );
        }

        // шаг 5: создаём локацию
        Location location = new Location();
        location.setTemplate(template);
        location.setOwner(character);
        location.setCity(city);
        location.setPlace(place);
        location.setUnit(reservedUnit == null ? buildingService.createDirect(place, characterId) : reservedUnit);
        location.setCode(normalizedCode);
        location.setName(request.name());
        location.setDescription(request.description());
        location.setIsPublic(request.type() == LocationType.BUSINESS || Boolean.TRUE.equals(request.isPublic()));
        location.setType(request.type());
        location.setWallet(Wallet.locationWallet());
        if (request.type() == LocationType.DEFAULT) location.setInviteCode(generateUniqueInviteCode());

        Location savedLocation = locationRepository.save(location);

        // шаг 3b: списываем Coin за создание (через порт оплаты)
        if (price > 0) {
            locationPaymentPort.chargeLocationCreation(characterId, price, savedLocation.getId());
        }

        // шаг 5: копируем базовые комнаты из шаблона
        // каждая TemplateRoom → новая Room в этой локации
        if (template.getTemplateRooms() != null) {
            var codes = new java.util.HashSet<String>();
            if (request.roomCodes() != null && (request.type() != LocationType.BUSINESS ||
                    !template.getTemplateRooms().stream().map(r -> r.getId()).collect(java.util.stream.Collectors.toSet())
                            .equals(request.roomCodes().keySet()))) {
                throw new IllegalArgumentException("Проверьте список комнат");
            }
            var templateRooms = template.getTemplateRooms().stream()
                    .sorted(java.util.Comparator.comparingInt(r -> r.getOrderIndex()))
                    .toList();
            for (int index = 0; index < templateRooms.size(); index++) {
                var templateRoom = templateRooms.get(index);
                Room room = new Room();
                room.setLocation(savedLocation);
                room.setName(templateRoom.getName());
                room.setDescription(templateRoom.getDescription());
                room.setOrderIndex(templateRoom.getOrderIndex());
                room.setIsCustom(false);   // базовая комната из шаблона
                room.setStoreHistory(true); // по умолчанию храним историю
                if (request.type() == LocationType.BUSINESS) {
                    String code = request.roomCodes() == null ? "ROOM_" + templateRoom.getId()
                            : request.roomCodes().get(templateRoom.getId());
                    code = normalizeRoomCode(code);
                    if (!codes.add(code)) throw new IllegalArgumentException("Коды комнат должны быть уникальными");
                    room.setCode(code);
                    room.setIsPrivate(index > 0);
                }
                roomRepository.save(room);
            }
        }

        // шаг 6: добавляем создателя как OWNER
        LocationUser ownerMember = new LocationUser();
        ownerMember.setLocation(savedLocation);
        ownerMember.setCharacter(character);
        ownerMember.setRole(LocationUserRole.OWNER);
        locationUserRepository.save(ownerMember);
        events.publishEvent(new LocationCreated(savedLocation));

        return savedLocation;
    }

    /**
     * Вступить в локацию по invite_code.
     * Вызывается когда пользователь перешёл по ссылке-приглашению.
     *
     * Что происходит:
     * 1. Находим локацию по коду
     * 2. Проверяем что персонаж ещё не в локации
     * 3. Добавляем запись в location_users
     */
    @Transactional
    public LocationUser joinByInviteCode(String inviteCode, Long characterId) {
        ChatUser character = lockCharacterForJoin(characterId);
        Location location = locationRepository.findByInviteCode(inviteCode)
                .orElseThrow(LocationNotFoundException::new);
        assertSameCity(location, character);
        requireOpenSystemLocation(location);
        return findOrCreateMembership(location, character);
    }

    @Transactional
    public LocationUser joinPublicLocation(Long locationId, Long characterId) {
        ChatUser character = lockCharacterForJoin(characterId);
        Location location = locationRepository.findById(locationId)
                .orElseThrow(() -> new LocationNotFoundException(locationId));
        assertSameCity(location, character);
        if (location.getType() == LocationType.SYSTEM || !Boolean.TRUE.equals(location.getIsPublic())) {
            throw new AccessDeniedException("Вступление без приглашения доступно только в публичную пользовательскую локацию");
        }
        return findOrCreateMembership(location, character);
    }

    private ChatUser lockCharacterForJoin(Long characterId) {
        return chatUserRepository.findByIdForUpdate(characterId)
                .orElseThrow(() -> new AccessDeniedException("Персонаж не найден"));
    }

    private LocationUser findOrCreateMembership(Location location, ChatUser character) {
        if (location.getType() != LocationType.DEFAULT) throw new AccessDeniedException("Только по назначению директора");
        Optional<LocationUser> existing = locationUserRepository
                .findByLocationIdAndCharacterId(location.getId(), character.getId());

        if (existing.isPresent()) {
            return existing.get();
        }

        LocationUser member = new LocationUser();
        member.setLocation(location);
        member.setCharacter(character);
        member.setRole(LocationUserRole.ROOMMATE);

        return locationUserRepository.save(member);
    }

    /**
     * Добавить кастомную комнату в расширяемую локацию.
     * Только владелец может добавлять комнаты.
     * Только если шаблон локации isExtendable = true.
     * Стоит extendPriceCoin Coin.
     */
    @Transactional
    public Room addCustomRoom(Long locationId,
                              Long characterId,
                              String roomName,
                              String roomDescription) {
        // получаем локацию
        Location location = locationRepository.findById(locationId)
                .orElseThrow(() -> new RuntimeException(
                        "Локация не найдена: " + locationId
                ));
        ChatUser character = requireCharacter(characterId);
        assertSameCity(location, character);
        requireOpenSystemLocation(location);

        // проверяем что это владелец
        LocationUser member = locationUserRepository
                .findByLocationIdAndCharacterId(locationId, characterId)
                .orElseThrow(() -> new RuntimeException("Вы не состоите в этой локации"));

        if (member.getRole() != LocationUserRole.OWNER) {
            throw new RuntimeException(
                    "Только владелец может добавлять комнаты"
            );
        }

        // проверяем что шаблон расширяемый
        LocationTemplate template = location.getTemplate();
        if (!template.getIsExtendable()) {
            throw new RuntimeException(
                    "Этот тип локации нельзя расширять"
            );
        }

        // проверяем баланс и списываем Coin через порт оплаты
        Long price = template.getExtendPriceCoin();
        if (price != null && price > 0) {
            if (character.getWallet().getBalance() < price) {
                throw new RuntimeException(
                        "Недостаточно Coin. Нужно: " + price +
                                ", есть: " + character.getWallet().getBalance()
                );
            }
            locationPaymentPort.chargeRoomExtension(characterId, price, locationId);
        }

        // определяем порядковый номер новой комнаты
        long roomCount = roomRepository.countByLocationId(locationId);

        // создаём комнату
        Room room = new Room();
        room.setLocation(location);
        room.setName(roomName);
        room.setDescription(roomDescription);
        if (location.getType() != LocationType.DEFAULT) {
            room.setCode("ROOM_" + java.util.UUID.randomUUID().toString().replace("-", "").toUpperCase(java.util.Locale.ROOT));
            room.setIsPrivate(true);
        }
        room.setIsCustom(true);   // помечаем что добавлена вручную
        room.setStoreHistory(true);
        room.setOrderIndex((int) roomCount + 1);

        return roomRepository.save(room);
    }

    static String normalizeRoomCode(String value) {
        String code = value == null ? "" : value.strip().toUpperCase(java.util.Locale.ROOT);
        if (!code.matches("[A-Z0-9_]{1,50}") || "DEFAULT".equals(code)) {
            throw new IllegalArgumentException("Код комнаты: A–Z, 0–9 и _, до 50 символов, кроме DEFAULT");
        }
        return code;
    }

    /**
     * Нормализовать код локации, придуманный игроком.
     *
     * <p>Код попадает прямо в URL ({@code /chat/location/:code/...}), поэтому
     * допускаем только безопасный алфавит и приводим к верхнему регистру:
     * {@code ivan_kvartira} и {@code IVAN_KVARTIRA} — это одна и та же локация.</p>
     *
     * @throws RuntimeException если код пустой, слишком короткий/длинный
     *                        или содержит недопустимые символы
     */
    private String normalizeLocationCode(String rawCode) {
        String code = rawCode == null ? "" : rawCode.trim().toUpperCase();

        if (code.isEmpty()) {
            throw new RuntimeException("Код локации обязателен");
        }
        if (code.length() < 3 || code.length() > 50) {
            throw new RuntimeException("Код локации должен быть от 3 до 50 символов");
        }
        if (!code.matches("[A-Z0-9_]+")) {
            throw new RuntimeException(
                    "Код локации может содержать только латинские буквы, цифры и «_»"
            );
        }
        return code;
    }

    private String generateUniqueInviteCode() {
        String code;
        do {
            code = UUID.randomUUID()
                    .toString()
                    .replace("-", "")
                    .substring(0, 8);
        } while (locationRepository.existsByInviteCode(code));
        return code;
    }

    /**
     * Покинуть локацию (для участника).
     */
    @Transactional
    public void leaveLocation(Long locationId, Long characterId) {
        assertLocationAccessible(locationId, characterId);
        LocationUser member = locationUserRepository
                .findByLocationIdAndCharacterId(locationId, characterId)
                .orElseThrow(() -> new RuntimeException("Вы не состоите в этой локации"));

        if (member.getRole() == LocationUserRole.OWNER) {
            throw new RuntimeException("Владелец не может покинуть локацию — только удалить");
        }

        locationUserRepository.delete(member);
        if (member.getLocation().getType() != LocationType.DEFAULT || requiresMembership(member.getLocation())) {
            events.publishEvent(new LocationVisitPolicy.AccessRevoked(locationId, characterId));
            mapChanges.changed(member.getLocation().getCity().getId());
        }
    }

    /**
     * Удалить локацию (только для владельца).
     * Удаляет всё — комнаты, сообщения, участников.
     */
    @Transactional
    public void deleteLocation(Long locationId, Long characterId) {
        assertLocationAccessible(locationId, characterId);
        LocationUser member = locationUserRepository
                .findByLocationIdAndCharacterId(locationId, characterId)
                .orElseThrow(() -> new RuntimeException("Вы не состоите в этой локации"));

        if (member.getLocation().getType() == LocationType.SYSTEM || member.getRole() != LocationUserRole.OWNER) {
            throw new RuntimeException("Только владелец может удалить локацию");
        }

        removeLocation(member.getLocation(), requireCharacter(characterId), false);
    }

    public record LocationClosing(Location location) {}

    @Transactional
    public void deleteBusinessForDebt(Long locationId, Long characterId) {
        Location location = locationRepository.findById(locationId)
                .orElseThrow(() -> new LocationNotFoundException(locationId));
        removeLocation(location, requireCharacter(characterId), true);
    }

    private void removeLocation(Location location, ChatUser actor, boolean forDebt) {
        Long locationId = location.getId();
        Long cityId = location.getCity().getId();
        assertSameCity(location, actor);
        placeRepository.lockInCity(location.getPlace().getId(), location.getCity().getId())
                .orElseThrow(() -> new LocationNotFoundException(locationId));
        cityRepository.findByIdForUpdate(cityId).orElseThrow();
        locationRepository.lockById(locationId).orElseThrow(() -> new LocationNotFoundException(locationId));
        if (forDebt) {
            if (!roles.managesCity(actor) || location.getType() != LocationType.BUSINESS
                    || !debts.hasRemovalDebt(locationId)) {
                throw new AccessDeniedException("Удаление за налоговый долг недоступно");
            }
        } else if (roles.role(location, actor.getId()) != LocationUserRole.OWNER) {
            throw new AccessDeniedException("Только владелец может удалить локацию");
        }
        events.publishEvent(new LocationClosing(location));

        // 1. Получаем все комнаты локации
        List<Room> rooms = roomRepository.findByLocationIdOrderByOrderIndex(locationId);
        List<Long> roomIds = rooms.stream().map(Room::getId).toList();

        // 2. Чистим содержимое комнат (сообщения). Владелец данных — слайс
        // chat.engines.chatRoom, поэтому работаем через его имплементацию
        // Обязательно ДО удаления rooms — иначе FK messages.room_id → rooms.id.
        roomContentCleaner.cleanRooms(roomIds);

        // 3. Удаляем room_read_status для всех комнат (иначе FK нарушается)
        if (!roomIds.isEmpty()) {
            roomReadStatusRepository.deleteByRoomIdIn(roomIds);
        }

        // 4. Удаляем комнаты
        roomRepository.deleteAll(rooms);

        // 5. Удаляем участников локации
        List<LocationUser> members = locationUserRepository.findByLocationId(locationId);
        if (!members.isEmpty()) {
            locationUserRepository.deleteAll(members);
        }

        // 6. Удаляем саму локацию
        Unit unit = location.getUnit();
        Building building = unit == null ? null : unit.getBuilding();
        locationRepository.deleteById(locationId);
        locationRepository.flush();
        wallets.delete(location.getWallet());
        events.publishEvent(new LocationVisitPolicy.AccessRevoked(locationId, null));
        mapChanges.changed(cityId);
        if (building != null && building.getMode() == Building.Mode.DIRECT) {
            buildingRepository.delete(building);
        }
    }
}
