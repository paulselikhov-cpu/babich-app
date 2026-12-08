package com.platform.chat.domain.location.service;

import com.platform.chat.domain.chatUser.entity.ChatUser;
import com.platform.chat.domain.district.entity.DistrictFacilityType;
import com.platform.chat.domain.district.repository.DistrictFacilityRepository;
import com.platform.chat.domain.district.repository.DistrictRepository;
import com.platform.chat.domain.location.entity.Location;
import com.platform.chat.domain.location.enums.LocationType;
import com.platform.chat.domain.location.enums.SystemLocationCode;
import com.platform.chat.domain.location.repository.LocationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class SystemLocationOwnershipService {

    private final DistrictRepository districtRepository;
    private final DistrictFacilityRepository facilityRepository;
    private final LocationRepository locationRepository;

    @Transactional
    public void assignMayorOwnership(Long districtId, ChatUser mayor) {
        districtRepository.findByIdForUpdate(districtId)
                .orElseThrow(() -> new IllegalArgumentException("Район не найден: " + districtId));
        if (!Objects.equals(mayor.getDistrictId(), districtId)) {
            throw new IllegalArgumentException("Мэр не принадлежит указанному району");
        }

        List<Location> locations = locationRepository.findByDistrictIdAndType(districtId, LocationType.SYSTEM);
        Location cityHall = locations.stream()
                .filter(location -> SystemLocationCode.CITY_HALL.equals(location.getCode()))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("В районе не найдена системная локация «Мэрия»"));
        cityHall.setOwner(mayor);

        boolean shopActive = facilityRepository.existsByDistrictIdAndFacilityTypeAndActiveTrue(
                districtId, DistrictFacilityType.SHOP);
        boolean warehouseActive = facilityRepository.existsByDistrictIdAndFacilityTypeAndActiveTrue(
                districtId, DistrictFacilityType.WAREHOUSE);
        for (Location location : locations) {
            boolean activeMayorFacility =
                    (shopActive && SystemLocationCode.GENERAL_MARKET.equals(location.getCode()))
                            || (warehouseActive && SystemLocationCode.WAREHOUSE.equals(location.getCode()));
            if (activeMayorFacility && location.getOwner() == null) {
                location.setOwner(mayor);
            }
        }
        locationRepository.saveAll(locations);
    }

    @Transactional
    public void clearMayorOwnership(Long districtId, Long mayorId) {
        districtRepository.findByIdForUpdate(districtId)
                .orElseThrow(() -> new IllegalArgumentException("Район не найден: " + districtId));
        List<Location> locations = locationRepository.findByDistrictIdAndType(districtId, LocationType.SYSTEM);
        locations.stream()
                .filter(location -> location.getOwner() != null
                        && Objects.equals(location.getOwner().getId(), mayorId))
                .forEach(location -> location.setOwner(null));
        locationRepository.saveAll(locations);
    }
}
