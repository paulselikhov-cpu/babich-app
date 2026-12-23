package com.platform.chat.domain.location.service;

import com.platform.chat.domain.chatUser.entity.ChatUser;
import com.platform.chat.domain.city.repository.CityRepository;
import com.platform.chat.domain.city.service.MayorActivity;
import com.platform.chat.domain.location.entity.Location;
import com.platform.chat.domain.location.enums.LocationType;
import com.platform.chat.domain.location.enums.SystemLocationCode;
import com.platform.chat.domain.location.repository.LocationRepository;
import com.platform.chat.domain.location.repository.LocationUserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Objects;
import java.time.Instant;

@Service
@RequiredArgsConstructor
public class SystemLocationOwnershipService {

    private final LocationRoles roles;
    private final LocationUserRepository members;
    private final CityRepository cityRepository;
    private final LocationRepository locationRepository;
    private final ApplicationEventPublisher events;

    public record MayorOwnershipChanged(Long cityId, Instant activityCheckAt) {}

    @Transactional
    public void assignMayorOwnership(Long cityId, ChatUser mayor) {
        var city = cityRepository.findByIdForUpdate(cityId)
                .orElseThrow(() -> new IllegalArgumentException("Город не найден: " + cityId));
        if (!Objects.equals(mayor.getCityId(), cityId)) {
            throw new IllegalArgumentException("Мэр не принадлежит указанному городу");
        }

        List<Location> locations = locationRepository.findByCityIdAndType(cityId, LocationType.SYSTEM);
        locations.stream()
                .filter(location -> SystemLocationCode.CITY_HALL.equals(location.getCode()))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("В городе не найдена системная локация «Мэрия»"));
        locations.stream().filter(Location::isOpen).forEach(location ->
                roles.assignOwner(locationRepository.lockById(location.getId()).orElseThrow(), mayor));
        Instant now = Instant.now();
        city.setMayorActivityUpdatedAt(now);
        city.setMayorActivityCheckAt(MayorActivity.dayEnd(now));
        events.publishEvent(new MayorOwnershipChanged(cityId, city.getMayorActivityCheckAt()));
    }

    @Transactional
    public void clearMayorOwnership(Long cityId, Long mayorId) {
        var city = cityRepository.findByIdForUpdate(cityId)
                .orElseThrow(() -> new IllegalArgumentException("Город не найден: " + cityId));
        List<Location> locations = locationRepository.findByCityIdAndType(cityId, LocationType.SYSTEM);
        locations.stream()
                .filter(location -> location.getOwner() != null
                        && Objects.equals(location.getOwner().getId(), mayorId))
                .forEach(location -> {
                    locationRepository.lockById(location.getId()).orElseThrow();
                    location.setOwner(null);
                    members.findByLocationIdAndCharacterId(location.getId(), mayorId)
                            .ifPresent(member -> roles.revoke(location, member));
                });
        locationRepository.saveAll(locations);
        city.setMayorActivityUpdatedAt(null);
        city.setMayorActivityCheckAt(null);
        events.publishEvent(new MayorOwnershipChanged(cityId, null));
    }
}
