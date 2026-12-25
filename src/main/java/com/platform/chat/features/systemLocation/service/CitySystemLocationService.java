package com.platform.chat.features.systemLocation.service;

import com.platform.chat.domain.chatUser.entity.ChatUser;
import com.platform.chat.domain.location.service.LocationRoles;
import com.platform.chat.domain.chatUser.repository.ChatUserRepository;
import com.platform.chat.domain.city.entity.City;
import com.platform.chat.domain.city.entity.MayorActivityEntry;
import com.platform.chat.domain.city.service.MayorActivity;
import com.platform.chat.domain.city.repository.CityRepository;
import com.platform.chat.domain.location.entity.Location;
import com.platform.chat.domain.location.enums.LocationType;
import com.platform.chat.domain.location.enums.SystemLocationCode;
import com.platform.chat.domain.location.repository.LocationRepository;
import com.platform.chat.domain.wallet.entity.Wallet;
import com.platform.chat.features.systemLocation.dto.CitySystemLocationOverview;
import com.platform.chat.features.systemLocation.dto.CitySystemLocationStatus;
import com.platform.chat.features.systemLocation.dto.SystemLocationDirectorCandidate;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.platform.chat.domain.room.entity.Room;
import com.platform.chat.domain.room.repository.RoomRepository;
import com.platform.chat.domain.worldMap.BuildingRepository;
import com.platform.chat.domain.worldMap.BuildingService;
import com.platform.chat.domain.worldMap.MapLayoutCatalog;
import com.platform.chat.domain.worldMap.PlaceRepository;
import com.platform.chat.engines.economy.service.EconomyCommands;
import com.platform.chat.engines.economy.service.WalletLedger;
import com.platform.chat.engines.transactionLog.enums.CoinUpdateReason;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class CitySystemLocationService {

    static long mintPrice(long count) {
        long result = 300;
        for (long i = 0; i < count; i++) result = Math.multiplyExact(result, 3);
        return result;
    }

    private long mintCount(Long cityId) {
        return locationRepository.plotLocations(cityId).stream()
                .filter(location -> location.getType() == LocationType.SYSTEM && SystemLocationCode.isMint(location.getCode())).count();
    }
    private final LocationRoles roles;
    private final CityRepository cityRepository;
    private final com.platform.chat.domain.city.service.CityMapChanges mapChanges;
    private final LocationRepository locationRepository;
    private final ChatUserRepository chatUserRepository;
    private final PlaceRepository places;
    private final BuildingRepository buildings;
    private final BuildingService buildingService;
    private final MapLayoutCatalog map;
    private final RoomRepository rooms;
    private final WalletLedger ledger;
    private final EconomyCommands commands;
    private final MayorActivity activity;

    @Transactional
    public CitySystemLocationOverview getOverview(Long cityId, Long characterId) {
        City city = cityRepository.findById(cityId)
                .orElseThrow(() -> new IllegalArgumentException("Город не найден: " + cityId));
        ChatUser actor = requireCityCharacter(cityId, characterId);
        long treasuryBalance = getSystemLocation(cityId, SystemLocationCode.CITY_HALL).getWallet().getBalance();

        List<CitySystemLocationStatus> locations = locationRepository
                .findByCityIdAndType(cityId, LocationType.SYSTEM).stream()
                .sorted(Comparator.comparing(Location::getId))
                .map(location -> toStatus(location))
                .toList();
        return new CitySystemLocationOverview(
                cityId, locationRepository.cityHallLevel(cityId), city.getMapVersion(), treasuryBalance, locations);
    }

    public record MintOffer(long cost, long base, long constructionCost, long balance) {}
    public record MintOpening(long locationId, long placeId, long mapVersion) {}

    @Transactional(readOnly = true)
    public MintOffer mintOffer(Long cityId, Long characterId, Long placeId) {
        City city = cityRepository.findById(cityId).orElseThrow();
        requireCurrentMayor(city, characterId);
        var place = places.findByIdAndCityId(placeId, cityId).orElseThrow();
        requireMintSite(cityId, place);
        long base = mintPrice(mintCount(cityId));
        return new MintOffer(Math.addExact(base, place.getConstructionCost()), base, place.getConstructionCost(),
                getSystemLocation(cityId, SystemLocationCode.CITY_HALL).getWallet().getBalance());
    }

    @Transactional
    public MintOpening openMint(Long cityId, Long characterId, Long placeId, long expectedCost, UUID requestId) {
        return commands.execute(characterId, requestId, "city:mint:" + cityId + ":" + placeId + ":" + expectedCost,
                MintOpening.class, mayor -> {
            var place = places.lockInCity(placeId, cityId).orElseThrow();
            City city = cityRepository.findByIdForUpdate(cityId).orElseThrow();
            requireCurrentMayor(city, mayor.getId());
            requireMintSite(cityId, place);
            long count = mintCount(cityId);
            long price = Math.addExact(mintPrice(count), place.getConstructionCost());
            if (expectedCost != price) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Стоимость открытия изменилась");
            }
            Location hall = getSystemLocation(cityId, SystemLocationCode.CITY_HALL);
            ledger.move(cityId, CoinUpdateReason.SYSTEM_LOCATION_OPEN, placeId,
                    Map.of(hall.getWallet().getId(), -price));

            Location mint = new Location();
            mint.setType(LocationType.SYSTEM);
            place.configure(place.access(map.plot(place.getLayoutKey())), place.getConstructionCost(), null);
            mint.setCode(count == 0 ? SystemLocationCode.MINT : SystemLocationCode.MINT + "_" + (count + 1));
            mint.setName(SystemLocationCode.displayName(SystemLocationCode.MINT) + (count == 0 ? "" : " №" + (count + 1)));
            mint.setCity(city);
            mint.setPlace(place);
            mint.setUnit(buildingService.createDirect(place, null));
            mint.setWallet(Wallet.locationWallet());
            mint.setOpenedAt(Instant.now());
            locationRepository.save(mint);
            roles.assignOwner(mint, mayor);

            Room room = new Room();
            room.setLocation(mint);
            room.setName("Цех");
            rooms.save(room);
            activity.record(city, MayorActivityEntry.Kind.DEVELOPMENT, Instant.now());
            mapChanges.changed(city);
            return new MintOpening(mint.getId(), placeId, city.getMapVersion());
        });
    }

    private void requireMintSite(Long cityId, com.platform.chat.domain.worldMap.Place place) {
        var plot = map.plot(place.getLayoutKey());
        if (plot == null || !plot.isIndustrial()) {
            throw new IllegalArgumentException("Выберите ячейку производственного района");
        }
        if (locationRepository.cityHallLevel(cityId) < map.minimumLevel(place)) {
            throw new IllegalStateException("Участок ещё не открыт");
        }
        if (buildings.findByPlaceId(place.getId()).isPresent()
                || locationRepository.existsByPlaceId(place.getId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Ячейка занята");
        }
    }

    @Transactional
    public CitySystemLocationOverview assignDirector(
            Long cityId,
            Long actorId,
            String locationCode,
            Long directorId
    ) {
        City city = cityRepository.findByIdForUpdate(cityId)
                .orElseThrow(() -> new IllegalArgumentException("Город не найден: " + cityId));
        requireCityCharacter(cityId, actorId);
        Location location = requireManagedLocation(cityId, locationCode);
        roles.delegateTo(locationRepository.lockById(location.getId()).orElseThrow(), actorId,
                requireCityCharacter(cityId, directorId));
        return getOverview(cityId, actorId);
    }

    @Transactional(readOnly = true)
    public List<SystemLocationDirectorCandidate> getDirectorCandidates(
            Long cityId,
            Long actorId,
            String locationCode,
            String namePrefix
    ) {
        requireCityCharacter(cityId, actorId);
        Location location = requireManagedLocation(cityId, locationCode);
        if (roles.role(location, actorId) != com.platform.chat.domain.location.enums.LocationUserRole.OWNER) {
            throw new AccessDeniedException("Недостаточно прав для выбора директора");
        }

        String prefix = namePrefix == null ? "" : namePrefix.trim();
        return chatUserRepository
                .findTop20ByCityIdAndIdNotAndCharacterNameStartingWithIgnoreCaseOrderByCharacterNameAsc(
                        cityId, actorId, prefix)
                .stream()
                .map(character -> new SystemLocationDirectorCandidate(
                        character.getId(), character.getCharacterName()))
                .toList();
    }

    private CitySystemLocationStatus toStatus(Location location) {
        ChatUser owner = location.getOwner();
        return new CitySystemLocationStatus(location.getCode(), location.getName(), location.isOpen(),
                false, null, null, location.getOpenedAt(),
                owner == null ? null : owner.getId(), owner == null ? null : owner.getCharacterName());
    }

    private Location getSystemLocation(Long cityId, String locationCode) {
        return locationRepository.findByCityIdAndCode(cityId, locationCode)
                .filter(location -> location.getType() == LocationType.SYSTEM)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Системная локация не найдена: " + locationCode));
    }

    private Location requireManagedLocation(Long cityId, String locationCode) {
        Location location = getSystemLocation(cityId, locationCode);
        if (!location.isOpen()) {
            throw new IllegalStateException("Сначала мэр должен открыть системную локацию");
        }
        return location;
    }


    private ChatUser requireCurrentMayor(City city, Long characterId) {
        ChatUser actor = requireCityCharacter(city.getId(), characterId);
        if (!roles.managesCity(actor)) {
            throw new AccessDeniedException("Открыть системную локацию может только директор мэрии");
        }
        return actor;
    }

    private ChatUser requireCityCharacter(Long cityId, Long characterId) {
        ChatUser character = chatUserRepository.findById(characterId)
                .orElseThrow(() -> new IllegalArgumentException("Персонаж не найден"));
        if (!Objects.equals(character.getCityId(), cityId)) {
            throw new AccessDeniedException("Персонаж не принадлежит этому городу");
        }
        return character;
    }

}
