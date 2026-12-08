package com.platform.chat.features.districtFacility.service;

import com.platform.chat.domain.chatUser.entity.ChatUser;
import com.platform.chat.domain.chatUser.enums.CivicRole;
import com.platform.chat.domain.chatUser.repository.ChatUserRepository;
import com.platform.chat.domain.district.entity.District;
import com.platform.chat.domain.district.entity.DistrictFacility;
import com.platform.chat.domain.district.entity.DistrictFacilityType;
import com.platform.chat.domain.district.entity.DistrictSettings;
import com.platform.chat.domain.district.repository.DistrictFacilityRepository;
import com.platform.chat.domain.district.repository.DistrictRepository;
import com.platform.chat.domain.district.service.DistrictSettingsService;
import com.platform.chat.domain.location.entity.Location;
import com.platform.chat.domain.location.enums.LocationType;
import com.platform.chat.domain.location.enums.SystemLocationCode;
import com.platform.chat.domain.location.repository.LocationRepository;
import com.platform.chat.domain.wallet.entity.Wallet;
import com.platform.chat.domain.wallet.repository.WalletRepository;
import com.platform.chat.features.districtFacility.dto.DistrictExpansionOverview;
import com.platform.chat.features.districtFacility.dto.DistrictFacilityStatus;
import com.platform.chat.features.districtFacility.dto.ShopDirectorCandidate;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Objects;
import java.util.List;

@Service
@RequiredArgsConstructor
public class DistrictFacilityService {

    private final DistrictRepository districtRepository;
    private final DistrictFacilityRepository facilityRepository;
    private final DistrictSettingsService settingsService;
    private final LocationRepository locationRepository;
    private final ChatUserRepository chatUserRepository;
    private final WalletRepository walletRepository;

    @Transactional
    public DistrictExpansionOverview getOverview(Long districtId, Long characterId) {
        District district = districtRepository.findById(districtId)
                .orElseThrow(() -> new IllegalArgumentException("Район не найден: " + districtId));
        ChatUser actor = requireDistrictCharacter(districtId, characterId);
        DistrictSettings settings = settingsService.getOrCreate(districtId);
        long treasuryBalance = getMayorOfficeWallet(districtId).getBalance();

        DistrictFacility shop = facilityRepository.findByDistrictIdAndFacilityType(
                districtId, DistrictFacilityType.SHOP).orElse(null);
        DistrictFacility warehouse = facilityRepository.findByDistrictIdAndFacilityType(
                districtId, DistrictFacilityType.WAREHOUSE).orElse(null);
        Location shopLocation = getFacilityLocation(districtId, DistrictFacilityType.SHOP);
        Location warehouseLocation = getFacilityLocation(districtId, DistrictFacilityType.WAREHOUSE);
        return new DistrictExpansionOverview(
                districtId,
                district.getDistrictLevel(),
                treasuryBalance,
                toStatus(shop, shopLocation, DistrictFacilityType.SHOP, settings, actor,
                        district.getDistrictLevel(), treasuryBalance),
                toStatus(warehouse, warehouseLocation, DistrictFacilityType.WAREHOUSE, settings, actor,
                        district.getDistrictLevel(), treasuryBalance)
        );
    }

    @Transactional
    public DistrictExpansionOverview purchase(
            Long districtId,
            Long characterId,
            DistrictFacilityType facilityType
    ) {
        District district = districtRepository.findByIdForUpdate(districtId)
                .orElseThrow(() -> new IllegalArgumentException("Район не найден: " + districtId));
        ChatUser mayor = requireCurrentMayor(district, characterId);
        DistrictSettings settings = settingsService.getOrCreate(districtId);
        DistrictFacility facility = facilityRepository.findByDistrictIdAndFacilityTypeForUpdate(
                districtId, facilityType).orElse(null);

        if (facility != null && facility.isActive()) {
            throw new IllegalStateException("Объект уже куплен");
        }

        int requiredLevel = requiredLevel(facilityType, settings);
        if (district.getDistrictLevel() < requiredLevel) {
            throw new IllegalStateException("Для покупки объекта требуется " + requiredLevel + " уровень района");
        }

        long cost = purchaseCost(facilityType, settings);
        Wallet treasury = getMayorOfficeWallet(districtId, true);
        if (treasury.getBalance() < cost) {
            throw new IllegalStateException(
                    "В казне мэрии недостаточно монет: требуется " + cost
                            + ", доступно " + treasury.getBalance());
        }

        treasury.setBalance(Math.subtractExact(treasury.getBalance(), cost));
        walletRepository.save(treasury);

        Location facilityLocation = getFacilityLocation(districtId, facilityType);
        if (facility == null) {
            facility = new DistrictFacility();
            facility.setDistrict(district);
            facility.setFacilityType(facilityType);
        }
        facility.setActive(true);
        facility.setPurchasedAt(Instant.now());
        facilityRepository.save(facility);
        facilityLocation.setOwner(mayor);
        locationRepository.save(facilityLocation);

        return getOverview(districtId, characterId);
    }

    @Transactional
    public DistrictExpansionOverview assignDirector(
            Long districtId,
            Long actorId,
            DistrictFacilityType facilityType,
            Long directorId
    ) {
        District district = districtRepository.findByIdForUpdate(districtId)
                .orElseThrow(() -> new IllegalArgumentException("Район не найден: " + districtId));
        ChatUser actor = requireDistrictCharacter(districtId, actorId);
        facilityRepository.findByDistrictIdAndFacilityTypeForUpdate(districtId, facilityType)
                .filter(DistrictFacility::isActive)
                .orElseThrow(() -> new IllegalStateException(
                        facilityType == DistrictFacilityType.SHOP
                                ? "Мэр еще не купил магазин!"
                                : "Мэр еще не купил склад!"));
        Location facilityLocation = getFacilityLocation(districtId, facilityType);
        if (actor.getCivicRole() != CivicRole.MAYOR
                && (facilityLocation.getOwner() == null
                || !Objects.equals(facilityLocation.getOwner().getId(), actorId))) {
            throw new AccessDeniedException("Назначить директора может только мэр или владелец объекта");
        }

        ChatUser director = requireDistrictCharacter(districtId, directorId);
        facilityLocation.setOwner(director);
        locationRepository.save(facilityLocation);
        return getOverview(districtId, actorId);
    }

    @Transactional(readOnly = true)
    public List<ShopDirectorCandidate> getDirectorCandidates(
            Long districtId,
            Long actorId,
            DistrictFacilityType facilityType,
            String namePrefix
    ) {
        ChatUser actor = requireDistrictCharacter(districtId, actorId);
        facilityRepository.findByDistrictIdAndFacilityType(districtId, facilityType)
                .filter(DistrictFacility::isActive)
                .orElseThrow(() -> new IllegalStateException(
                        facilityType == DistrictFacilityType.SHOP
                                ? "Мэр еще не купил магазин!"
                                : "Мэр еще не купил склад!"));
        Location facilityLocation = getFacilityLocation(districtId, facilityType);
        if (actor.getCivicRole() != CivicRole.MAYOR
                && (facilityLocation.getOwner() == null
                || !Objects.equals(facilityLocation.getOwner().getId(), actorId))) {
            throw new AccessDeniedException("Недостаточно прав для выбора директора");
        }
        String prefix = namePrefix == null ? "" : namePrefix.trim();
        return chatUserRepository
                .findTop20ByDistrictIdAndCivicRoleNotAndCharacterNameStartingWithIgnoreCaseOrderByCharacterNameAsc(
                        districtId, CivicRole.MAYOR, prefix)
                .stream()
                .map(character -> new ShopDirectorCandidate(character.getId(), character.getCharacterName()))
                .toList();
    }

    @Transactional(readOnly = true)
    public boolean isPurchased(Long districtId, DistrictFacilityType facilityType) {
        return facilityRepository.existsByDistrictIdAndFacilityTypeAndActiveTrue(districtId, facilityType);
    }

    private DistrictFacilityStatus toStatus(
            DistrictFacility facility,
            Location facilityLocation,
            DistrictFacilityType type,
            DistrictSettings settings,
            ChatUser actor,
            int districtLevel,
            long treasuryBalance
    ) {
        int requiredLevel = requiredLevel(type, settings);
        boolean active = facility != null && facility.isActive();
        ChatUser owner = active ? facilityLocation.getOwner() : null;
        long cost = purchaseCost(type, settings);
        return new DistrictFacilityStatus(
                type.name(),
                active,
                !active && actor.getCivicRole() == CivicRole.MAYOR
                        && districtLevel >= requiredLevel && treasuryBalance >= cost,
                cost,
                requiredLevel,
                owner == null ? null : owner.getId(),
                owner == null ? null : owner.getCharacterName()
        );
    }

    private Location getFacilityLocation(Long districtId, DistrictFacilityType facilityType) {
        String code = facilityType == DistrictFacilityType.SHOP
                ? SystemLocationCode.GENERAL_MARKET
                : SystemLocationCode.WAREHOUSE;
        return locationRepository.findByDistrictIdAndCode(districtId, code)
                .filter(location -> location.getType() == LocationType.SYSTEM)
                .orElseThrow(() -> new IllegalStateException("В районе не найдена системная локация " + code));
    }

    private ChatUser requireCurrentMayor(District district, Long characterId) {
        ChatUser actor = requireDistrictCharacter(district.getId(), characterId);
        if (actor.getCivicRole() != CivicRole.MAYOR) {
            throw new AccessDeniedException("Купить объект может только действующий мэр района");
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

    private Wallet getMayorOfficeWallet(Long districtId) {
        return getMayorOfficeWallet(districtId, false);
    }

    private Wallet getMayorOfficeWallet(Long districtId, boolean forUpdate) {
        Location cityHall = locationRepository
                .findByDistrictIdAndCode(districtId, SystemLocationCode.CITY_HALL)
                .orElseThrow(() -> new IllegalStateException("В районе не найдена системная локация «Мэрия»"));
        if (cityHall.getType() != LocationType.SYSTEM || cityHall.getWallet() == null) {
            throw new IllegalStateException("У мэрии не настроен кошелёк");
        }
        if (!forUpdate) {
            return cityHall.getWallet();
        }
        return walletRepository.findByIdForUpdate(cityHall.getWallet().getId())
                .orElseThrow(() -> new IllegalStateException("Кошелёк мэрии не найден"));
    }

    private long purchaseCost(DistrictFacilityType type, DistrictSettings settings) {
        return type == DistrictFacilityType.SHOP
                ? settings.getShopPurchaseCost()
                : settings.getWarehousePurchaseCost();
    }

    private int requiredLevel(DistrictFacilityType type, DistrictSettings settings) {
        return type == DistrictFacilityType.WAREHOUSE ? settings.getWarehouseRequiredLevel() : 1;
    }
}
