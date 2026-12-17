package com.platform.chat.features.systemLocation.service;

import com.platform.chat.domain.chatUser.entity.ChatUser;
import com.platform.chat.domain.chatUser.enums.CivicRole;
import com.platform.chat.domain.chatUser.repository.ChatUserRepository;
import com.platform.chat.domain.city.entity.City;
import com.platform.chat.domain.city.entity.CitySettings;
import com.platform.chat.domain.city.repository.CityRepository;
import com.platform.chat.domain.city.service.CitySettingsService;
import com.platform.chat.domain.location.entity.Location;
import com.platform.chat.domain.location.enums.LocationType;
import com.platform.chat.domain.location.enums.SystemLocationCode;
import com.platform.chat.domain.location.repository.LocationRepository;
import com.platform.chat.domain.wallet.entity.Wallet;
import com.platform.chat.domain.wallet.repository.WalletRepository;
import com.platform.chat.features.systemLocation.dto.CitySystemLocationOverview;
import com.platform.chat.features.systemLocation.dto.CitySystemLocationStatus;
import com.platform.chat.features.systemLocation.dto.SystemLocationDirectorCandidate;
import com.platform.chat.domain.location.port.LocationVisitPolicy;
import org.springframework.context.ApplicationEventPublisher;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class CitySystemLocationService {

    private final ApplicationEventPublisher events;
    private final CityRepository cityRepository;
    private final com.platform.chat.domain.city.service.CityMapChanges mapChanges;
    private final CitySettingsService settingsService;
    private final LocationRepository locationRepository;
    private final ChatUserRepository chatUserRepository;
    private final WalletRepository walletRepository;

    @Transactional
    public CitySystemLocationOverview getOverview(Long cityId, Long characterId) {
        City city = cityRepository.findById(cityId)
                .orElseThrow(() -> new IllegalArgumentException("Город не найден: " + cityId));
        ChatUser actor = requireCityCharacter(cityId, characterId);
        CitySettings settings = settingsService.getOrCreate(cityId);
        long treasuryBalance = getMayorOfficeWallet(cityId, false).getBalance();

        List<CitySystemLocationStatus> locations = locationRepository
                .findByCityIdAndType(cityId, LocationType.SYSTEM).stream()
                .sorted(Comparator.comparing(Location::getId))
                .map(location -> toStatus(location, city, settings, actor, treasuryBalance))
                .toList();
        return new CitySystemLocationOverview(
                cityId, city.getCityLevel(), city.getMapVersion(), treasuryBalance, locations);
    }

    @Transactional
    public CitySystemLocationOverview open(
            Long cityId,
            Long characterId,
            String locationCode
    ) {
        City city = cityRepository.findByIdForUpdate(cityId)
                .orElseThrow(() -> new IllegalArgumentException("Город не найден: " + cityId));
        ChatUser mayor = requireCurrentMayor(city, characterId);
        Location location = getSystemLocation(cityId, locationCode);
        if (location.isOpen()) {
            throw new IllegalStateException("Системная локация уже открыта");
        }

        CitySettings settings = settingsService.getOrCreate(cityId);
        OpeningRule rule = getOpeningRule(locationCode, settings);
        if (rule == null) {
            throw new IllegalStateException("Правила открытия этой локации ещё не настроены");
        }
        if (city.getCityLevel() < rule.requiredLevel()) {
            throw new IllegalStateException(
                    "Для открытия локации требуется " + rule.requiredLevel() + " уровень города");
        }

        Wallet treasury = getMayorOfficeWallet(cityId, true);
        if (treasury.getBalance() < rule.cost()) {
            throw new IllegalStateException(
                    "В казне мэрии недостаточно монет: требуется " + rule.cost()
                            + ", доступно " + treasury.getBalance());
        }

        treasury.setBalance(Math.subtractExact(treasury.getBalance(), rule.cost()));
        walletRepository.save(treasury);
        location.setOpen(true);
        location.setOpenedAt(Instant.now());
        if (isManagedLocation(locationCode)) {
            location.setOwner(mayor);
        }
        locationRepository.save(location);
        mapChanges.changed(city);
        return getOverview(cityId, characterId);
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
        ChatUser actor = requireCityCharacter(cityId, actorId);
        Location location = requireManagedLocation(cityId, locationCode);
        if (actor.getCivicRole() != CivicRole.MAYOR
                && (location.getOwner() == null
                || !Objects.equals(location.getOwner().getId(), actorId))) {
            throw new AccessDeniedException("Назначить директора может только мэр или владелец объекта");
        }

        ChatUser director = requireCityCharacter(cityId, directorId);
        if (location.getOwner() != null && !Objects.equals(location.getOwner().getId(), directorId)) {
            events.publishEvent(new LocationVisitPolicy.AccessRevoked(location.getId(), location.getOwner().getId()));
        }
        location.setOwner(director);
        locationRepository.save(location);
        return getOverview(cityId, actorId);
    }

    @Transactional(readOnly = true)
    public List<SystemLocationDirectorCandidate> getDirectorCandidates(
            Long cityId,
            Long actorId,
            String locationCode,
            String namePrefix
    ) {
        ChatUser actor = requireCityCharacter(cityId, actorId);
        Location location = requireManagedLocation(cityId, locationCode);
        if (actor.getCivicRole() != CivicRole.MAYOR
                && (location.getOwner() == null
                || !Objects.equals(location.getOwner().getId(), actorId))) {
            throw new AccessDeniedException("Недостаточно прав для выбора директора");
        }

        String prefix = namePrefix == null ? "" : namePrefix.trim();
        return chatUserRepository
                .findTop20ByCityIdAndCivicRoleNotAndCharacterNameStartingWithIgnoreCaseOrderByCharacterNameAsc(
                        cityId, CivicRole.MAYOR, prefix)
                .stream()
                .map(character -> new SystemLocationDirectorCandidate(
                        character.getId(), character.getCharacterName()))
                .toList();
    }

    private CitySystemLocationStatus toStatus(
            Location location,
            City city,
            CitySettings settings,
            ChatUser actor,
            long treasuryBalance
    ) {
        OpeningRule rule = getOpeningRule(location.getCode(), settings);
        boolean availableToOpen = !location.isOpen()
                && rule != null
                && actor.getCivicRole() == CivicRole.MAYOR
                && city.getCityLevel() >= rule.requiredLevel()
                && treasuryBalance >= rule.cost();
        ChatUser owner = location.getOwner();
        return new CitySystemLocationStatus(
                location.getCode(),
                location.getName(),
                location.isOpen(),
                availableToOpen,
                rule == null ? null : rule.cost(),
                rule == null ? null : rule.requiredLevel(),
                location.getOpenedAt(),
                owner == null ? null : owner.getId(),
                owner == null ? null : owner.getCharacterName()
        );
    }

    private OpeningRule getOpeningRule(String locationCode, CitySettings settings) {
        return switch (locationCode) {
            case SystemLocationCode.GENERAL_MARKET -> new OpeningRule(settings.getShopUnlockCost(), 1);
            case SystemLocationCode.WAREHOUSE -> new OpeningRule(
                    settings.getWarehouseUnlockCost(), settings.getWarehouseUnlockRequiredLevel());
            default -> null;
        };
    }

    private Location getSystemLocation(Long cityId, String locationCode) {
        return locationRepository.findByCityIdAndCode(cityId, locationCode)
                .filter(location -> location.getType() == LocationType.SYSTEM)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Системная локация не найдена: " + locationCode));
    }

    private Location requireManagedLocation(Long cityId, String locationCode) {
        if (!isManagedLocation(locationCode)) {
            throw new IllegalArgumentException("Для этой системной локации назначение директора не поддерживается");
        }
        Location location = getSystemLocation(cityId, locationCode);
        if (!location.isOpen()) {
            throw new IllegalStateException("Сначала мэр должен открыть системную локацию");
        }
        return location;
    }

    private boolean isManagedLocation(String locationCode) {
        return SystemLocationCode.GENERAL_MARKET.equals(locationCode)
                || SystemLocationCode.WAREHOUSE.equals(locationCode);
    }

    private ChatUser requireCurrentMayor(City city, Long characterId) {
        ChatUser actor = requireCityCharacter(city.getId(), characterId);
        if (actor.getCivicRole() != CivicRole.MAYOR) {
            throw new AccessDeniedException("Открыть системную локацию может только действующий мэр города");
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

    private Wallet getMayorOfficeWallet(Long cityId, boolean forUpdate) {
        Location cityHall = getSystemLocation(cityId, SystemLocationCode.CITY_HALL);
        if (cityHall.getWallet() == null) {
            throw new IllegalStateException("У мэрии не настроен кошелёк");
        }
        if (!forUpdate) {
            return cityHall.getWallet();
        }
        return walletRepository.findByIdForUpdate(cityHall.getWallet().getId())
                .orElseThrow(() -> new IllegalStateException("Кошелёк мэрии не найден"));
    }

    private record OpeningRule(long cost, int requiredLevel) {
    }
}
