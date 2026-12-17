package com.platform.chat.features.worldMap;

import com.platform.auth.service.JwtService;
import com.platform.chat.domain.chatUser.service.ChatUserService;
import com.platform.chat.domain.city.repository.CityRepository;
import com.platform.chat.domain.location.entity.Location;
import com.platform.chat.domain.location.enums.SystemLocationCode;
import com.platform.chat.domain.location.repository.LocationRepository;
import com.platform.chat.domain.location.repository.LocationUserRepository;
import com.platform.chat.domain.location.service.LocationService;
import com.platform.chat.domain.worldMap.Building;
import com.platform.chat.domain.worldMap.BuildingRepository;
import com.platform.chat.domain.worldMap.Entrance;
import com.platform.chat.domain.worldMap.EntranceRepository;
import com.platform.chat.domain.worldMap.MapLayout;
import com.platform.chat.domain.worldMap.MapLayoutCatalog;
import com.platform.chat.domain.worldMap.Place;
import com.platform.chat.domain.worldMap.PlaceRepository;
import jakarta.annotation.PostConstruct;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.Principal;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import static com.platform.chat.features.worldMap.WorldMapResponse.Availability.*;
import static com.platform.chat.features.worldMap.WorldMapResponse.Action.*;
import static com.platform.chat.domain.location.enums.LocationType.SYSTEM;

@RestController
@RequiredArgsConstructor
public class WorldMapController {
    private final ChatUserService characters;
    private final CityRepository cities;
    private final PlaceRepository places;
    private final BuildingRepository buildings;
    private final EntranceRepository entrances;
    private final LocationRepository locations;
    private final LocationUserRepository memberships;
    private final LocationService permissions;
    private final MapLayoutCatalog catalog;
    private final JwtService world;
    private final ObjectMapper mapper;

    @PostConstruct
    void validateReservations() {
        Set<String> codes = catalog.layout().places().stream().map(MapLayout.Plot::systemCode)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        if (!codes.equals(SystemLocationCode.all())) {
            throw new IllegalStateException("Aurora must reserve a place for each system location");
        }
    }

    @GetMapping("/api/map")
    @Transactional(readOnly = true)
    public WorldMapResponse map(Principal principal, @RequestParam Long characterId,
                               @RequestParam(required = false) Integer layoutVersion,
                               @RequestParam(defaultValue = "") String revisions) {
        characters.assertCharacterOwnedBy(principal.getName(), characterId);
        if (revisions.length() > 4096) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        var character = characters.getChatUserById(characterId);
        var city = cities.findById(character.getCityId()).orElseThrow();
        var layout = catalog.layout();
        Map<Long, List<Location>> occupied = locations.findByCityId(city.getId()).stream()
                .collect(Collectors.groupingBy(location -> location.getPlace().getId()));
        Map<Long, List<Entrance>> cityEntrances = entrances.findByPlaceCityIdOrderByNumber(city.getId()).stream()
                .collect(Collectors.groupingBy(entrance -> entrance.getPlace().getId()));
        Map<Long, Building> cityBuildings = buildings.findByPlaceCityId(city.getId()).stream()
                .collect(Collectors.toMap(building -> building.getPlace().getId(), building -> building));
        Set<Long> membershipIds = new HashSet<>(memberships.findLocationIdsByCharacterId(characterId));
        var lots = places.findAllByCityId(city.getId());
        var states = lots.stream().sorted(Comparator.comparing(Place::getLayoutKey)).map(place -> {
            var plot = catalog.plot(place.getLayoutKey());
            var building = cityBuildings.get(place.getId());
            return state(place.getId(), plot, firstLocation(occupied.get(place.getId())), membershipIds, building,
                    cityEntrances.getOrDefault(place.getId(), List.of()), city.getCityLevel(), characterId);
        }).toList();
        long startPlaceId = lots.stream().filter(place -> {
            Building building = cityBuildings.get(place.getId());
            return place.getLayoutKey().equals(layout.homeKey()) && building != null
                    && characterId.equals(building.getOwnerId());
        }).findFirst().orElseGet(() -> lots.stream().filter(place -> place.getLayoutKey().equals(layout.squareKey()))
                .findFirst().orElseThrow()).getId();
        boolean cachedLayout = Objects.equals(layoutVersion, layout.version());
        Map<String, String> known = new HashMap<>();
        if (cachedLayout) {
            for (String revision : revisions.split(",")) {
                int separator = revision.indexOf(':');
                if (separator > 0) known.put(revision.substring(0, separator), revision.substring(separator + 1));
            }
        }
        Map<String, WorldMapResponse.Sector> sectors = new HashMap<>();
        states.stream().collect(Collectors.groupingBy(state -> catalog.plot(state.key()).zone()))
                .forEach((zone, rows) -> {
                    String revision = revision(rows);
                    sectors.put(zone, new WorldMapResponse.Sector(revision, revision.equals(known.get(zone)) ? null : rows));
                });
        return new WorldMapResponse(world.worldId(), city.getId(), city.getCityLevel(), city.getMapVersion(),
                layout.version(), cachedLayout ? null : layout, sectors, startPlaceId);
    }

    private String revision(List<WorldMapResponse.PlaceState> rows) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(mapper.writeValueAsBytes(rows));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    @GetMapping("/api/places/{placeId}")
    @Transactional(readOnly = true)
    public WorldMapResponse.PlaceState address(
            Principal principal, @PathVariable Long placeId, @RequestParam Long characterId) {
        characters.assertCharacterOwnedBy(principal.getName(), characterId);
        var character = characters.getChatUserById(characterId);
        var place = places.findByIdAndCityId(placeId, character.getCityId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Участок не найден"));
        Location location = firstLocation(locations.findByPlaceId(placeId));
        Building building = buildings.findByPlaceId(placeId).orElse(null);
        var addressEntrances = building == null ? List.<Entrance>of() : entrances.findByBuildingIdOrderByNumber(building.getId());
        Set<Long> membershipIds = new HashSet<>(memberships.findLocationIdsByCharacterId(characterId));
        return state(place.getId(), catalog.plot(place.getLayoutKey()), location, membershipIds, building, addressEntrances,
                place.getCity().getCityLevel(), characterId);
    }

    @GetMapping("/api/places/by-location/{code}")
    @Transactional(readOnly = true)
    public WorldMapResponse.LocationAddress locationAddress(
            Principal principal, @PathVariable String code, @RequestParam Long characterId) {
        characters.assertCharacterOwnedBy(principal.getName(), characterId);
        var character = characters.getChatUserById(characterId);
        var location = locations.findByCityIdAndCode(character.getCityId(), code)
                .filter(candidate -> permissions.hasAccess(candidate, characterId, character.getCityId()))
                .filter(candidate -> catalog.minimumLevel(catalog.plot(candidate.getPlace().getLayoutKey()))
                        <= candidate.getCity().getCityLevel())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Адрес не найден"));
        return new WorldMapResponse.LocationAddress(location.getPlace().getId(), location.getId(), entranceId(location));
    }

    @GetMapping("/api/places/search")
    @Transactional(readOnly = true)
    public List<WorldMapResponse.SearchAddress> search(Principal principal, @RequestParam Long characterId,
                                                       @RequestParam(defaultValue = "") String q) {
        characters.assertCharacterOwnedBy(principal.getName(), characterId);
        if (q.length() > 100) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Запрос слишком длинный");
        var character = characters.getChatUserById(characterId);
        Set<Long> memberIds = new HashSet<>(memberships.findLocationIdsByCharacterId(characterId));
        String code = q.strip().toUpperCase(Locale.ROOT);
        return locations.findByCityId(character.getCityId()).stream()
                .filter(location -> code.isEmpty() ? memberIds.contains(location.getId()) : location.getCode().startsWith(code))
                .filter(location -> location.getType() == SYSTEM ? location.isOpen()
                        : !permissions.requiresMembership(location) || memberIds.contains(location.getId()))
                .filter(this::zoneOpen)
                .sorted(java.util.Comparator.comparing(Location::getCode))
                .limit(30)
                .map(this::searchAddress).toList();
    }

    record Invite(@NotBlank @Size(max = 80) String code) {}

    @PostMapping("/api/places/invitations")
    @Transactional
    public WorldMapResponse.SearchAddress invite(Principal principal, @RequestParam Long characterId,
                                                  @Valid @RequestBody Invite invite) {
        characters.assertCharacterOwnedBy(principal.getName(), characterId);
        var location = permissions.joinByInviteCode(invite.code().strip(), characterId).getLocation();
        if (!zoneOpen(location)) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Адрес недоступен");
        return searchAddress(location);
    }

    private boolean zoneOpen(Location location) {
        return catalog.minimumLevel(catalog.plot(location.getPlace().getLayoutKey()))
                <= location.getCity().getCityLevel();
    }

    private WorldMapResponse.SearchAddress searchAddress(Location location) {
        var place = location.getPlace();
        return new WorldMapResponse.SearchAddress(location.getCode(), location.getName(), catalog.plot(place.getLayoutKey()).address(),
                place.getId(), location.getId(), entranceId(location));
    }

    private Long entranceId(Location location) {
        var unit = location.getUnit();
        return unit != null && unit.getEntrance().getBuilding().getMode() == Building.Mode.DIRECTORY
                ? unit.getEntrance().getId() : null;
    }

    private Location firstLocation(List<Location> locations) {
        return locations == null || locations.isEmpty() ? null : locations.getFirst();
    }

    private WorldMapResponse.PlaceState state(long id, MapLayout.Plot plot, Location location, Set<Long> memberships,
                                             Building building, List<Entrance> addressEntrances, int cityLevel, Long characterId) {
        int minimumLevel = catalog.minimumLevel(plot);
        if (cityLevel < minimumLevel) {
            return new WorldMapResponse.PlaceState(id, plot.key(), plot.address(), LOCKED_ZONE, NONE, null,
                    plot.building(), List.of(), minimumLevel, false);
        }
        if (building != null && building.getMode() == Building.Mode.DIRECTORY) {
            var availableEntrances = addressEntrances.stream()
                    .map(entrance -> new WorldMapResponse.EntranceAddress(entrance.getId(), entrance.getNumber())).toList();
            return new WorldMapResponse.PlaceState(id, plot.key(), plot.address(), BUILT, CHOOSE_ENTRANCE, null,
                    "tower", availableEntrances, minimumLevel, characterId.equals(building.getOwnerId()));
        }
        if (plot.reservedForSystem() && (location == null || !location.isOpen())) {
            return new WorldMapResponse.PlaceState(id, plot.key(), plot.address(), CLOSED_SERVICE, NONE, null, plot.building(), List.of(), minimumLevel, false);
        }
        if (location == null) {
            return plot.building() == null
                    ? new WorldMapResponse.PlaceState(id, plot.key(), plot.address(), VACANT, CREATE, null, null, List.of(), minimumLevel, false)
                    : new WorldMapResponse.PlaceState(id, plot.key(), plot.address(), BUILT, NONE, null, plot.building(), List.of(), minimumLevel, false);
        }
        String artwork = SystemLocationCode.GENERAL_MARKET.equals(plot.systemCode()) ? "market" : plot.building();
        if (artwork == null && location.getType() != SYSTEM) {
            artwork = "PRIVATE_HOUSE".equals(location.getTemplate().getCode()) ? "cottage" : "block";
        }
        if (permissions.requiresMembership(location) && !memberships.contains(location.getId())) {
            return new WorldMapResponse.PlaceState(id, plot.key(), plot.address(), PRIVATE, NONE, null, artwork, List.of(), minimumLevel, false);
        }
        var entry = new WorldMapResponse.AddressedLocation(location.getId(), location.getCode(), location.getName(),
                location.getType().name());
        return new WorldMapResponse.PlaceState(id, plot.key(), plot.address(), location.getType() == SYSTEM ? OPEN_SERVICE : BUILT,
                ENTER, entry, artwork, List.of(), minimumLevel, false);
    }
}
