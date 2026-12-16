package com.platform.chat.features.worldTravel;

import com.platform.chat.domain.chatUser.repository.ChatUserRepository;
import com.platform.chat.domain.location.entity.Location;
import com.platform.chat.domain.location.repository.LocationRepository;
import com.platform.chat.domain.location.port.LocationVisitPolicy;
import com.platform.chat.domain.location.service.LocationService;
import com.platform.chat.domain.room.repository.RoomRepository;
import com.platform.chat.domain.worldMap.Building;
import com.platform.chat.domain.worldMap.BuildingRepository;
import com.platform.chat.domain.worldMap.EntranceRepository;
import com.platform.chat.domain.worldMap.MapLayoutCatalog;
import com.platform.chat.domain.worldMap.Place;
import com.platform.chat.domain.worldMap.PlaceRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Service
@RequiredArgsConstructor
class TravelService implements LocationVisitPolicy {
    record Trip(long targetPlaceId, long startedAt, long arrivesAt, List<RoadRouter.RoutePoint> path) {}
    record VisitedLocation(long id, String code) {}
    record Position(long placeId, long version, long serverTime, Trip trip, Long entranceId, VisitedLocation location, Long roomId) {}
    private record ActiveRoom(Long locationId, Long roomId, long visitVersion) {}
    record Preview(long fromPlaceId, long targetPlaceId, long version, long durationMs,
                   List<RoadRouter.RoutePoint> path) {}

    private final ChatUserRepository characters;
    private final PositionRepository positions;
    private final JourneyRepository journeys;
    private final PlaceRepository places;
    private final BuildingRepository buildings;
    private final MapLayoutCatalog catalog;
    private final RoadRouter roads;
    private final EntranceRepository entrances;
    private final LocationRepository locations;
    private final LocationService permissions;
    private final VisitCommandRepository visitCommands;
    private final RoomRepository rooms;
    private final ApplicationEventPublisher events;
    private final ConcurrentHashMap<Long, ActiveRoom> activeRooms = new ConcurrentHashMap<>();

    @Transactional
    public Position position(Long characterId) {
        var position = load(characterId);
        return snapshot(position, finishArrival(position));
    }

    @Transactional
    public Preview preview(Long characterId, long targetId, long version) {
        var position = load(characterId);
        finishArrival(position);
        return preview(position, target(position, targetId), version);
    }

    @Transactional
    public Position depart(Long characterId, long targetId, long version, UUID requestId) {
        var position = load(characterId);
        Instant now = finishArrival(position);
        var previous = journeys.findByCharacterIdAndRequestId(characterId, requestId);
        if (previous.isPresent()) {
            var trip = previous.get();
            if (trip.getTarget().getId() != targetId || trip.getFromVersion() != version) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Идентификатор уже использован");
            }
            return snapshot(position, now);
        }
        Place target = target(position, targetId);
        var preview = preview(position, target, version);
        Instant startedAt = Instant.now();
        var trip = journeys.save(new Journey(position.getCharacter(), requestId, version, target,
                catalog.layout().version(), startedAt, startedAt.plusMillis(preview.durationMs()), preview.path()));
        boolean leaving = position.getLocationId() != null;
        position.depart(trip);
        if (leaving) refreshDelivery(position);
        events.publishEvent(new WorldPositionChanged(characterId));
        return snapshot(position, startedAt);
    }

    @Transactional
    public Position visit(Long characterId, long version, UUID requestId, VisitCommand.Kind kind, Long targetId) {
        var position = load(characterId);
        Instant now = finishArrival(position);
        var previous = visitCommands.findByCharacterIdAndRequestId(characterId, requestId);
        if (previous.isPresent()) {
            if (!previous.get().matches(version, kind, targetId)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Идентификатор уже использован");
            }
            return snapshot(position, now);
        }
        if (position.getVersion() != version || position.getJourney() != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Положение изменилось");
        }
        switch (kind) {
            case ENTRANCE -> enterCorridor(position, targetId);
            case LOCATION -> enterLocation(position, targetId);
            case EXIT -> {
                if (position.getEntranceId() != null || position.getLocationId() != null) position.exit();
            }
        }
        visitCommands.save(new VisitCommand(characterId, requestId, version, kind, targetId));
        refreshDelivery(position);
        events.publishEvent(new WorldPositionChanged(characterId));
        return snapshot(position, now);
    }

    @Transactional
    public long enterRoom(Long characterId, Long locationId, Long roomId, Long previousVersion) {
        var position = load(characterId);
        requireLocation(position, locationId);
        permissions.assertRoomBelongsToLocation(roomId, locationId, characterId);
        if (previousVersion != null && (position.getVersion() != previousVersion || !roomId.equals(position.getRoomId()))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Активная комната изменилась");
        }
        if (!roomId.equals(position.getRoomId())) position.switchRoom(roomId);
        refreshDelivery(position);
        return position.getVersion();
    }

    @Override
    @Transactional
    public void requireLocation(Long characterId, Long locationId) {
        requireLocation(load(characterId), locationId);
    }

    @Override
    @Transactional
    public long requireRoom(Long characterId, Long roomId) {
        var position = load(characterId);
        if (!roomId.equals(position.getRoomId())) throw new AccessDeniedException("Нужно войти в комнату");
        requireLocation(position, rooms.findById(roomId)
                .map(room -> room.getLocation().getId()).orElseThrow(() -> new AccessDeniedException("Комната недоступна")));
        return position.getVersion();
    }

    @Override
    @Transactional
    public void requireRoom(Long characterId, Long roomId, Long expectedVersion) {
        if (expectedVersion == null || requireRoom(characterId, roomId) != expectedVersion) {
            throw new AccessDeniedException("Активная комната изменилась");
        }
    }

    @Override
    @Transactional
    public void leaveRoom(Long characterId, Long roomId, long expectedVersion) {
        var position = load(characterId);
        if (position.getVersion() == expectedVersion && roomId.equals(position.getRoomId())) {
            position.switchRoom(null);
            refreshDelivery(position);
        }
    }

    @Override
    public boolean canDeliverRoom(Long characterId, Long roomId, long visitVersion) {
        var active = activeRooms.get(characterId);
        return active != null && roomId.equals(active.roomId()) && active.visitVersion() == visitVersion;
    }

    @Override
    public boolean canDeliverLocation(Long characterId, Long locationId) {
        var active = activeRooms.get(characterId);
        return active != null && locationId.equals(active.locationId());
    }

    @Override
    @Transactional(readOnly = true)
    public VisitSnapshot currentVisit(Long characterId) {
        var position = positions.findById(characterId).orElse(null);
        if (position == null || position.getLocationId() == null) return null;
        var character = position.getCharacter();
        var location = locations.findById(position.getLocationId()).orElse(null);
        if (location == null || !permissions.hasAccess(location, characterId, character.getCityId())) return null;
        return new VisitSnapshot(position.getLocationId(), position.getRoomId(), position.getVersion());
    }

    @Override
    @Transactional
    public void requirePurchasePosition(Long characterId, Long placeId, Long entranceId) {
        var position = load(characterId);
        finishArrival(position);
        requireOpenZone(position.getPlace());
        if (!placeId.equals(position.getPlace().getId()) || position.getLocationId() != null
                || position.getJourney() != null || !Objects.equals(entranceId, position.getEntranceId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Подойдите к месту покупки");
        }
    }

    @TransactionalEventListener
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void accessRevoked(AccessRevoked event) {
        var affected = event.characterId() == null
                ? positions.findCharacterIdsVisiting(event.locationId()) : List.of(event.characterId());
        activeRooms.replaceAll((id, room) -> event.locationId().equals(room.locationId())
                && (event.characterId() == null || event.characterId().equals(id))
                ? new ActiveRoom(null, null, room.visitVersion() + 1)
                : room);
        positions.evacuate(event.locationId(), event.characterId());
        affected.forEach(id -> events.publishEvent(new WorldPositionChanged(id)));
    }

    private void requireLocation(CharacterPosition position, Long locationId) {
        if (!locationId.equals(position.getLocationId()) || visibleVisit(position) == null) {
            throw new AccessDeniedException("Нужно войти в локацию");
        }
    }

    private void refreshDelivery(CharacterPosition position) {
        Long characterId = position.getCharacter().getId();
        ActiveRoom room = new ActiveRoom(position.getLocationId(), position.getRoomId(), position.getVersion());
        long version = position.getVersion();
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                activeRooms.compute(characterId, (id, previous) ->
                        previous != null && previous.visitVersion() > version ? previous : room);
            }
        });
        events.publishEvent(new VisitChanged(characterId));
    }

    private void enterCorridor(CharacterPosition position, Long entranceId) {
        var character = position.getCharacter();
        var entrance = entrances.findByIdAndPlaceCityId(entranceId, character.getCityId())
                .filter(candidate -> candidate.getBuilding().getMode() == Building.Mode.DIRECTORY)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Подъезд не найден"));
        if (position.getEntranceId() != null || position.getLocationId() != null
                || !entrance.getPlace().getId().equals(position.getPlace().getId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Подойдите к подъезду");
        }
        requireOpenZone(entrance.getPlace());
        position.enterCorridor(entranceId);
    }

    private void enterLocation(CharacterPosition position, Long locationId) {
        var character = position.getCharacter();
        var location = locations.findById(locationId)
                .filter(candidate -> permissions.hasAccess(candidate, character.getId(), character.getCityId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Локация недоступна"));
        var unit = location.getUnit();
        Long requiredEntrance = unit != null && unit.getEntrance().getBuilding().getMode() == Building.Mode.DIRECTORY
                ? unit.getEntrance().getId() : null;
        if (position.getLocationId() != null || !location.getPlace().getId().equals(position.getPlace().getId())
                || !Objects.equals(requiredEntrance, position.getEntranceId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Подойдите к входу");
        }
        requireOpenZone(location.getPlace());
        position.enterLocation(locationId);
    }

    private CharacterPosition load(Long characterId) {
        var player = characters.findByIdForUpdate(characterId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Персонаж не найден"));
        return positions.findById(characterId).orElseGet(() -> {
            Long cityId = player.getCityId();
            var home = places.findByCityIdAndLayoutKey(cityId, catalog.layout().homeKey())
                    .filter(place -> buildings.findByPlaceId(place.getId())
                            .filter(building -> characterId.equals(building.getOwnerId())).isPresent());
            Place start = home.orElseGet(() ->
                    places.findByCityIdAndLayoutKey(cityId, catalog.layout().squareKey()).orElseThrow());
            return positions.save(new CharacterPosition(player, start));
        });
    }

    private Instant finishArrival(CharacterPosition position) {
        Instant now = Instant.now();
        if (position.getJourney() != null && !position.getJourney().getArrivesAt().isAfter(now)) {
            position.arrive();
            events.publishEvent(new WorldPositionChanged(position.getCharacterId()));
        }
        return now;
    }

    private Place target(CharacterPosition position, long targetId) {
        return places.findByIdAndCityId(targetId, position.getCharacter().getCityId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Участок не найден"));
    }

    private Preview preview(CharacterPosition position, Place target, long version) {
        if (position.getVersion() != version || position.getJourney() != null
                || (position.getEntranceId() != null && position.getLocationId() == null)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Положение изменилось");
        }
        var from = catalog.plot(position.getPlace().getLayoutKey());
        var to = catalog.plot(target.getLayoutKey());
        requireOpenZone(target);
        var path = roads.path(from.entranceNodeId(), to.entranceNodeId(), target.getCity().getCityLevel());
        if (path.size() < 2) throw new ResponseStatusException(HttpStatus.CONFLICT, "Путь недоступен");
        long duration = Math.max(450, Math.round(path.getLast().distance() * 17));
        return new Preview(position.getPlace().getId(), target.getId(), version, duration, path);
    }

    private void requireOpenZone(Place place) {
        if (catalog.minimumLevel(catalog.plot(place.getLayoutKey())) > place.getCity().getCityLevel()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Зона закрыта");
        }
    }

    private Position snapshot(CharacterPosition position, Instant now) {
        var journey = position.getJourney();
        Trip trip = journey == null ? null : new Trip(journey.getTarget().getId(), journey.getStartedAt().toEpochMilli(),
                journey.getArrivesAt().toEpochMilli(), journey.getPath());
        Location location = visibleVisit(position);
        var visit = location == null ? null : new VisitedLocation(location.getId(), location.getCode());
        return new Position(position.getPlace().getId(), position.getVersion(), now.toEpochMilli(), trip,
                position.getEntranceId(), visit, position.getRoomId());
    }

    private Location visibleVisit(CharacterPosition position) {
        if (position.getLocationId() == null) return null;
        var character = position.getCharacter();
        var location = locations.findById(position.getLocationId())
                .filter(candidate -> permissions.hasAccess(candidate, character.getId(), character.getCityId()))
                .orElse(null);
        if (location == null) {
            position.exit();
            refreshDelivery(position);
            events.publishEvent(new WorldPositionChanged(character.getId()));
        }
        return location;
    }
}
