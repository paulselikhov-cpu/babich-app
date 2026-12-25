package com.platform.chat.features.systemLocation.service;

import com.platform.chat.domain.chatUser.repository.ChatUserRepository;
import com.platform.chat.domain.chatUser.service.ChatUserService;
import com.platform.chat.domain.city.service.CityMapChanges;
import com.platform.chat.domain.location.enums.LocationType;
import com.platform.chat.domain.location.enums.SystemLocationCode;
import com.platform.chat.domain.location.repository.LocationRepository;
import com.platform.chat.domain.location.service.LocationRoles;
import com.platform.chat.domain.worldMap.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.security.Principal;
import java.util.*;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/cities/{cityId}/territories")
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class TerritoryController {
    private final ChatUserService users;
    private final ChatUserRepository characters;
    private final LocationRoles roles;
    private final MapLayoutCatalog layout;
    private final LocationRepository locations;
    private final BuildingRepository buildings;
    private final PlaceRepository places;
    private final CityMapChanges changes;

    record Person(long id, String name) {}
    record Entry(long id, String address, String zone, boolean built, String building, String artwork, Place.Access access,
                 long cost, Person holder, long revision) {}
    record Registry(int level, int free, int built, List<String> zones, List<Entry> rows) {}
    record Site(long id, String address) {}
    record Construction(int level, long base, List<Site> sites, List<Site> mints) {}
    record Update(@NotNull Place.Access access, @NotNull @Min(0) @Max(9007199254740991L) Long cost,
                  @Positive Long holderId, @NotNull @PositiveOrZero Long revision) {}

    private Long mayor(Long cityId, Principal principal) {
        var actor = users.getChatUserByUserNameAndCity(principal.getName(), cityId);
        if (!roles.managesCity(actor)) throw new AccessDeniedException("Только для мэра");
        return actor.getId();
    }

    private boolean occupied(MapLayout.Plot plot) {
        return plot.reservedForSystem() || plot.building() != null;
    }

    @GetMapping("/people")
    public List<Person> people(@PathVariable Long cityId, Principal principal, @RequestParam String q) {
        Long actorId = mayor(cityId, principal);
        return characters.findTop20ByCityIdAndIdNotAndCharacterNameStartingWithIgnoreCaseOrderByCharacterNameAsc(
                cityId, actorId, q.strip()).stream().map(c -> new Person(c.getId(), c.getCharacterName())).toList();
    }

    @GetMapping("/construction")
    public Construction construction(@PathVariable Long cityId, Principal principal) {
        mayor(cityId, principal);
        int level = locations.cityHallLevel(cityId);
        var mints = new ArrayList<Site>();
        var sites = new ArrayList<Site>();
        var used = buildings.findByPlaceCityId(cityId).stream().map(b -> b.getPlace().getId()).collect(Collectors.toSet());
        var mintIds = new HashSet<Long>();
        for (var location : locations.plotLocations(cityId)) {
            used.add(location.getPlaceId());
            if (location.getType() == LocationType.SYSTEM && SystemLocationCode.isMint(location.getCode())) {
                mintIds.add(location.getPlaceId());
            }
        }
        for (var place : places.findAllByCityId(cityId)) {
            if (mintIds.contains(place.getId())) {
                mints.add(new Site(place.getId(), layout.plot(place.getLayoutKey()).address()));
            }
            var plot = layout.plot(place.getLayoutKey());
            if (plot.isIndustrial() && level >= layout.minimumLevel(place) && !occupied(plot) && !used.contains(place.getId())) {
                sites.add(new Site(place.getId(), plot.address()));
            }
        }
        sites.sort(Comparator.comparing(Site::address));
        mints.sort(Comparator.comparing(Site::address));
        return new Construction(level, CitySystemLocationService.mintPrice(mints.size()), sites, mints);
    }

    @GetMapping
    public Registry list(@PathVariable Long cityId, Principal principal,
                         @RequestParam(defaultValue = "false") boolean built,
                         @RequestParam(defaultValue = "") String q, @RequestParam(defaultValue = "") String zone,
                         @RequestParam(defaultValue = "0") int page) {
        mayor(cityId, principal);
        int level = locations.cityHallLevel(cityId);
        var names = new HashMap<Long, String>();
        var towers = new HashSet<Long>();
        var usedIds = new HashSet<Long>();
        for (var building : buildings.findByPlaceCityId(cityId)) {
            usedIds.add(building.getPlace().getId());
            if (building.getMode() == Building.Mode.DIRECTORY) towers.add(building.getPlace().getId());
        }
        for (var location : locations.plotLocations(cityId)) {
            usedIds.add(location.getPlaceId());
            if (!towers.contains(location.getPlaceId())) names.put(location.getPlaceId(), location.getName());
        }
        var zones = new TreeSet<String>();
        var matches = new ArrayList<Place>();
        int taken = 0, free = 0;
        for (Place place : places.findAllByCityId(cityId)) {
            if (level < layout.minimumLevel(place)) continue;
            var plot = layout.plot(place.getLayoutKey());
            zones.add(plot.zone());
            if ((!zone.isBlank() && !zone.equals(plot.zone())) ||
                    !plot.address().toUpperCase(Locale.ROOT).contains(q.strip().toUpperCase(Locale.ROOT))) continue;
            boolean used = occupied(plot) || usedIds.contains(place.getId());
            if (used) taken++; else free++;
            if (used == built) matches.add(place);
        }
        var batch = matches.stream().sorted(Comparator.comparing(p -> layout.plot(p.getLayoutKey()).address()))
                .skip(Math.max(page, 0) * 20L).limit(20).toList();
        var holders = new HashMap<Long, Person>();
        characters.findAllById(batch.stream().map(Place::getPermitHolderId).filter(Objects::nonNull).toList())
                .stream().filter(c -> cityId.equals(c.getCityId()))
                .forEach(c -> holders.put(c.getId(), new Person(c.getId(), c.getCharacterName())));
        var rows = batch.stream().map(place -> {
            var plot = layout.plot(place.getLayoutKey());
            return new Entry(place.getId(), plot.address(), plot.zone(), built, names.get(place.getId()),
                    towers.contains(place.getId()) ? "tower" : plot.building(),
                    place.access(plot), place.getConstructionCost(), holders.get(place.getPermitHolderId()), place.getRevision());
        }).toList();
        return new Registry(level, free, taken, List.copyOf(zones), rows);
    }

    @PutMapping("/{id}")
    @Transactional
    public long update(@PathVariable Long cityId, @PathVariable Long id, Principal principal, @Valid @RequestBody Update update) {
        var place = places.lockInCity(id, cityId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        Long actor = mayor(cityId, principal);
        if (layout.minimumLevel(place) > locations.cityHallLevel(cityId)) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        if (place.getRevision() != update.revision() || occupied(layout.plot(place.getLayoutKey()))
                || buildings.findByPlaceId(id).isPresent() || locations.existsByPlaceId(id)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Условия изменились. Обновите реестр");
        }
        if (update.holderId() != null && (update.access() != Place.Access.PRIVATE || actor.equals(update.holderId())
                || characters.findById(update.holderId()).filter(c -> cityId.equals(c.getCityId())).isEmpty())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Проверьте получателя разрешения");
        }
        place.configure(update.access(), update.cost(), update.holderId());
        changes.changed(cityId);
        return id;
    }
}
