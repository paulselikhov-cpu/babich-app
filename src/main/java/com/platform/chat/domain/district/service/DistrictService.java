package com.platform.chat.domain.district.service;

import com.platform.chat.domain.district.entity.District;
import com.platform.chat.domain.location.entity.Location;
import com.platform.chat.domain.location.enums.LocationType;
import com.platform.chat.domain.district.repository.DistrictRepository;
import com.platform.chat.domain.district.repository.DistrictFacilityRepository;
import com.platform.chat.domain.location.repository.LocationRepository;
import com.platform.chat.domain.location.enums.SystemLocationCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Сервис для работы с районами и их системными локациями
 */
@Service
@RequiredArgsConstructor
public class DistrictService {

    private final DistrictRepository districtRepository;
    private final LocationRepository locationRepository;
    private final DistrictFacilityRepository facilityRepository;

    /**
     * Получить все районы вместе с их системными локациями
     */
    @Transactional(readOnly = true)
    public List<District> getAllDistricts() {
        return districtRepository.findAllWithSystemLocations();
    }

    /**
     * Получить район по ID вместе с его системными локациями
     */
    @Transactional(readOnly = true)
    public District getDistrictById(Long id) {
        return districtRepository.findByIdWithSystemLocations(id)
                .orElseThrow(() -> new RuntimeException("Район с id=" + id + " не найден"));
    }

    /**
     * Получить район по коду
     */
    @Transactional(readOnly = true)
    public District getDistrictByCode(String code) {
        return districtRepository.findByCode(code)
                .orElseThrow(() -> new RuntimeException("Район с кодом '" + code + "' не найден"));
    }

    /**
     * Получить все системные локации района
     */
    @Transactional(readOnly = true)
    public List<Location> getSystemLocationsByDistrict(Long districtId) {
        Set<String> visibleCodes = getVisibleFacilityLocationCodes(districtId);
        return locationRepository.findByDistrictIdAndType(districtId, LocationType.SYSTEM).stream()
                .filter(location -> !isPurchasableFacility(location.getCode())
                        || visibleCodes.contains(location.getCode()))
                .toList();
    }

    /**
     * Системные магазин и склад появляются в публичном списке района только после покупки.
     */
    @Transactional(readOnly = true)
    public Set<String> getVisibleFacilityLocationCodes(Long districtId) {
        return facilityRepository.findAllByDistrictIdAndActiveTrue(districtId).stream()
                .map(facility -> switch (facility.getFacilityType()) {
                    case SHOP -> SystemLocationCode.GENERAL_MARKET;
                    case WAREHOUSE -> SystemLocationCode.WAREHOUSE;
                })
                .collect(Collectors.toSet());
    }

    private boolean isPurchasableFacility(String code) {
        return SystemLocationCode.GENERAL_MARKET.equals(code)
                || SystemLocationCode.WAREHOUSE.equals(code);
    }

    /**
     * Получить конкретную системную локацию района по её code
     * (например, мэрию или полицейский участок конкретного района).
     *
     * <p>Адресация по {@code code}, а не по {@link LocationType}: тип различает
     * лишь SYSTEM/DEFAULT/BUSINESS и не указывает, какая это локация.
     * Ожидается одна из констант {@link com.platform.chat.domain.location.enums.SystemLocationCode}.</p>
     */
    @Transactional(readOnly = true)
    public Location getSystemLocationByCode(Long districtId, String code) {
        return locationRepository.findByDistrictIdAndCode(districtId, code)
                .filter(l -> l.getType() == LocationType.SYSTEM)
                .orElseThrow(() -> new RuntimeException(
                        "Системная локация " + code + " в районе " + districtId + " не найдена"
                ));
    }
}