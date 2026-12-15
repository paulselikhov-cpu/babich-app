package com.platform.chat.features.systemLocation.service;

import com.platform.chat.domain.chatUser.entity.ChatUser;
import com.platform.chat.domain.chatUser.enums.CivicRole;
import com.platform.chat.domain.chatUser.repository.ChatUserRepository;
import com.platform.chat.domain.district.entity.District;
import com.platform.chat.domain.district.entity.DistrictSettings;
import com.platform.chat.domain.district.repository.DistrictRepository;
import com.platform.chat.domain.district.service.DistrictSettingsService;
import com.platform.chat.domain.location.entity.Location;
import com.platform.chat.domain.location.enums.LocationType;
import com.platform.chat.domain.location.enums.SystemLocationCode;
import com.platform.chat.domain.location.repository.LocationRepository;
import com.platform.chat.domain.wallet.entity.Wallet;
import com.platform.chat.domain.wallet.repository.WalletRepository;
import com.platform.chat.features.systemLocation.dto.DistrictSystemLocationOverview;
import com.platform.chat.features.systemLocation.dto.DistrictSystemLocationStatus;
import com.platform.chat.features.systemLocation.dto.SystemLocationDirectorCandidate;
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
public class DistrictSystemLocationService {

    private final DistrictRepository districtRepository;
    private final com.platform.chat.domain.district.service.DistrictMapChanges mapChanges;
    private final DistrictSettingsService settingsService;
    private final LocationRepository locationRepository;
    private final ChatUserRepository chatUserRepository;
    private final WalletRepository walletRepository;

    @Transactional
    public DistrictSystemLocationOverview getOverview(Long districtId, Long characterId) {
        District district = districtRepository.findById(districtId)
                .orElseThrow(() -> new IllegalArgumentException("Район не найден: " + districtId));
        ChatUser actor = requireDistrictCharacter(districtId, characterId);
        DistrictSettings settings = settingsService.getOrCreate(districtId);
        long treasuryBalance = getMayorOfficeWallet(districtId, false).getBalance();

        List<DistrictSystemLocationStatus> locations = locationRepository
                .findByDistrictIdAndType(districtId, LocationType.SYSTEM).stream()
                .sorted(Comparator.comparing(Location::getId))
                .map(location -> toStatus(location, district, settings, actor, treasuryBalance))
                .toList();
        return new DistrictSystemLocationOverview(
                districtId, district.getDistrictLevel(), district.getMapVersion(), treasuryBalance, locations);
    }

    @Transactional
    public DistrictSystemLocationOverview open(
            Long districtId,
            Long characterId,
            String locationCode
    ) {
        District district = districtRepository.findByIdForUpdate(districtId)
                .orElseThrow(() -> new IllegalArgumentException("Район не найден: " + districtId));
        ChatUser mayor = requireCurrentMayor(district, characterId);
        Location location = getSystemLocation(districtId, locationCode);
        if (location.isOpen()) {
            throw new IllegalStateException("Системная локация уже открыта");
        }

        DistrictSettings settings = settingsService.getOrCreate(districtId);
        OpeningRule rule = getOpeningRule(locationCode, settings);
        if (rule == null) {
            throw new IllegalStateException("Правила открытия этой локации ещё не настроены");
        }
        if (district.getDistrictLevel() < rule.requiredLevel()) {
            throw new IllegalStateException(
                    "Для открытия локации требуется " + rule.requiredLevel() + " уровень района");
        }

        Wallet treasury = getMayorOfficeWallet(districtId, true);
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
        mapChanges.changed(district);
        return getOverview(districtId, characterId);
    }

    @Transactional
    public DistrictSystemLocationOverview assignDirector(
            Long districtId,
            Long actorId,
            String locationCode,
            Long directorId
    ) {
        District district = districtRepository.findByIdForUpdate(districtId)
                .orElseThrow(() -> new IllegalArgumentException("Район не найден: " + districtId));
        ChatUser actor = requireDistrictCharacter(districtId, actorId);
        Location location = requireManagedLocation(districtId, locationCode);
        if (actor.getCivicRole() != CivicRole.MAYOR
                && (location.getOwner() == null
                || !Objects.equals(location.getOwner().getId(), actorId))) {
            throw new AccessDeniedException("Назначить директора может только мэр или владелец объекта");
        }

        ChatUser director = requireDistrictCharacter(districtId, directorId);
        location.setOwner(director);
        locationRepository.save(location);
        return getOverview(districtId, actorId);
    }

    @Transactional(readOnly = true)
    public List<SystemLocationDirectorCandidate> getDirectorCandidates(
            Long districtId,
            Long actorId,
            String locationCode,
            String namePrefix
    ) {
        ChatUser actor = requireDistrictCharacter(districtId, actorId);
        Location location = requireManagedLocation(districtId, locationCode);
        if (actor.getCivicRole() != CivicRole.MAYOR
                && (location.getOwner() == null
                || !Objects.equals(location.getOwner().getId(), actorId))) {
            throw new AccessDeniedException("Недостаточно прав для выбора директора");
        }

        String prefix = namePrefix == null ? "" : namePrefix.trim();
        return chatUserRepository
                .findTop20ByDistrictIdAndCivicRoleNotAndCharacterNameStartingWithIgnoreCaseOrderByCharacterNameAsc(
                        districtId, CivicRole.MAYOR, prefix)
                .stream()
                .map(character -> new SystemLocationDirectorCandidate(
                        character.getId(), character.getCharacterName()))
                .toList();
    }

    private DistrictSystemLocationStatus toStatus(
            Location location,
            District district,
            DistrictSettings settings,
            ChatUser actor,
            long treasuryBalance
    ) {
        OpeningRule rule = getOpeningRule(location.getCode(), settings);
        boolean availableToOpen = !location.isOpen()
                && rule != null
                && actor.getCivicRole() == CivicRole.MAYOR
                && district.getDistrictLevel() >= rule.requiredLevel()
                && treasuryBalance >= rule.cost();
        ChatUser owner = location.getOwner();
        return new DistrictSystemLocationStatus(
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

    private OpeningRule getOpeningRule(String locationCode, DistrictSettings settings) {
        return switch (locationCode) {
            case SystemLocationCode.GENERAL_MARKET -> new OpeningRule(settings.getShopUnlockCost(), 1);
            case SystemLocationCode.WAREHOUSE -> new OpeningRule(
                    settings.getWarehouseUnlockCost(), settings.getWarehouseUnlockRequiredLevel());
            default -> null;
        };
    }

    private Location getSystemLocation(Long districtId, String locationCode) {
        return locationRepository.findByDistrictIdAndCode(districtId, locationCode)
                .filter(location -> location.getType() == LocationType.SYSTEM)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Системная локация не найдена: " + locationCode));
    }

    private Location requireManagedLocation(Long districtId, String locationCode) {
        if (!isManagedLocation(locationCode)) {
            throw new IllegalArgumentException("Для этой системной локации назначение директора не поддерживается");
        }
        Location location = getSystemLocation(districtId, locationCode);
        if (!location.isOpen()) {
            throw new IllegalStateException("Сначала мэр должен открыть системную локацию");
        }
        return location;
    }

    private boolean isManagedLocation(String locationCode) {
        return SystemLocationCode.GENERAL_MARKET.equals(locationCode)
                || SystemLocationCode.WAREHOUSE.equals(locationCode);
    }

    private ChatUser requireCurrentMayor(District district, Long characterId) {
        ChatUser actor = requireDistrictCharacter(district.getId(), characterId);
        if (actor.getCivicRole() != CivicRole.MAYOR) {
            throw new AccessDeniedException("Открыть системную локацию может только действующий мэр района");
        }
        return actor;
    }

    private ChatUser requireDistrictCharacter(Long districtId, Long characterId) {
        ChatUser character = chatUserRepository.findById(characterId)
                .orElseThrow(() -> new IllegalArgumentException("Персонаж не найден"));
        if (!Objects.equals(character.getDistrictId(), districtId)) {
            throw new AccessDeniedException("Персонаж не принадлежит этому району");
        }
        return character;
    }

    private Wallet getMayorOfficeWallet(Long districtId, boolean forUpdate) {
        Location cityHall = getSystemLocation(districtId, SystemLocationCode.CITY_HALL);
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
