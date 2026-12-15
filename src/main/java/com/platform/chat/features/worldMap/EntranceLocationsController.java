package com.platform.chat.features.worldMap;

import com.platform.chat.domain.chatUser.service.ChatUserService;
import com.platform.chat.domain.location.entity.Location;
import com.platform.chat.domain.location.enums.LocationType;
import com.platform.chat.domain.location.repository.LocationRepository;
import com.platform.chat.domain.location.repository.LocationUserRepository;
import com.platform.chat.domain.location.service.LocationService;
import com.platform.chat.domain.worldMap.Building;
import com.platform.chat.domain.worldMap.EntranceRepository;
import com.platform.chat.domain.worldMap.MapLayoutCatalog;
import com.platform.chat.domain.worldMap.Unit;
import com.platform.chat.domain.worldMap.UnitRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.security.Principal;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@RestController
@RequiredArgsConstructor
public class EntranceLocationsController {
    private final ChatUserService characters;
    private final EntranceRepository entrances;
    private final UnitRepository units;
    private final LocationRepository locations;
    private final LocationUserRepository memberships;
    private final LocationService permissions;
    private final MapLayoutCatalog catalog;

    enum Door { OPEN, CLOSED, AVAILABLE }
    record Entry(long unitId, int number, Door door, WorldMapResponse.AddressedLocation location) {}
    record EntrancePage(String address, int number, List<Entry> entries, Integer nextCursor) {}

    @GetMapping("/api/entrances/{entranceId}/locations")
    @Transactional(readOnly = true)
    public EntrancePage list(
            Principal principal, @PathVariable Long entranceId, @RequestParam Long characterId,
            @RequestParam(defaultValue = "0") int cursor, @RequestParam(defaultValue = "20") int limit,
            @RequestParam(defaultValue = "") String q, @RequestParam(required = false) LocationType type) {
        characters.assertCharacterOwnedBy(principal.getName(), characterId);
        var character = characters.getChatUserById(characterId);
        var entrance = entrances.findByIdAndPlaceDistrictId(entranceId, character.getDistrictId())
                .filter(candidate -> candidate.getBuilding().getMode() == Building.Mode.DIRECTORY)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Подъезд не найден"));
        var plot = catalog.plot(entrance.getPlace().getLayoutKey());
        if (catalog.minimumLevel(plot) > entrance.getPlace().getDistrict().getDistrictLevel()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Зона закрыта");
        }
        if (cursor < 0 || limit < 1 || limit > 50 || q.length() > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Некорректные параметры списка");
        }

        var unitLocations = locations.findByUnitEntranceId(entranceId).stream()
                .collect(Collectors.toMap(location -> location.getUnit().getId(), Function.identity()));
        Set<Long> memberLocations = new HashSet<>(memberships.findLocationIdsByCharacterId(characterId));
        String query = q.strip().toLowerCase(Locale.ROOT);
        var entries = units.findByEntranceIdOrderByNumber(entranceId).stream()
                .filter(unit -> unit.getNumber() > cursor)
                .map(unit -> present(unit, unitLocations.get(unit.getId()), memberLocations))
                .filter(Objects::nonNull)
                .filter(entry -> matches(entry, query, type))
                .limit(limit + 1L)
                .toList();
        var page = entries.size() > limit ? entries.subList(0, limit) : entries;
        Integer next = entries.size() > limit ? page.getLast().number() : null;
        return new EntrancePage(plot.address(), entrance.getNumber(), page, next);
    }

    private Entry present(Unit unit, Location location, Set<Long> memberLocations) {
        if (location == null) {
            return unit.isListed() ? new Entry(unit.getId(), unit.getNumber(), Door.AVAILABLE, null) : null;
        }
        if (permissions.requiresMembership(location) && !memberLocations.contains(location.getId())) {
            return new Entry(unit.getId(), unit.getNumber(), Door.CLOSED, null);
        }
        var addressed = new WorldMapResponse.AddressedLocation(location.getId(), location.getCode(), location.getName(),
                location.getType().name());
        return new Entry(unit.getId(), unit.getNumber(), Door.OPEN, addressed);
    }

    private boolean matches(Entry entry, String query, LocationType type) {
        var location = entry.location();
        if (type != null && (location == null || !type.name().equals(location.type()))) return false;
        return query.isEmpty() || String.valueOf(entry.number()).equals(query)
                || (location != null && (location.title().toLowerCase(Locale.ROOT).contains(query)
                        || location.code().toLowerCase(Locale.ROOT).contains(query)));
    }
}
