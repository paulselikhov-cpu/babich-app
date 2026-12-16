package com.platform.chat.domain.city.service;

import com.platform.chat.domain.city.entity.City;
import com.platform.chat.domain.location.entity.Location;
import com.platform.chat.domain.location.enums.LocationType;
import com.platform.chat.domain.city.repository.CityRepository;
import com.platform.chat.domain.location.repository.LocationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Сервис для работы с городами и их системными локациями
 */
@Service
@RequiredArgsConstructor
public class CityService {

    private final CityRepository cityRepository;
    private final LocationRepository locationRepository;

    /**
     * Получить все города вместе с их системными локациями
     */
    @Transactional(readOnly = true)
    public List<City> getAllCities() {
        return cityRepository.findAllWithSystemLocations();
    }

    /**
     * Получить город по ID вместе с его системными локациями
     */
    @Transactional(readOnly = true)
    public City getCityById(Long id) {
        return cityRepository.findByIdWithSystemLocations(id)
                .orElseThrow(() -> new RuntimeException("Город с id=" + id + " не найден"));
    }

    /**
     * Получить город по коду
     */
    @Transactional(readOnly = true)
    public City getCityByCode(String code) {
        return cityRepository.findByCode(code)
                .orElseThrow(() -> new RuntimeException("Город с кодом '" + code + "' не найден"));
    }

    /**
     * Получить все системные локации города
     */
    @Transactional(readOnly = true)
    public List<Location> getSystemLocationsByCity(Long cityId) {
        return locationRepository.findByCityIdAndType(cityId, LocationType.SYSTEM).stream()
                .filter(Location::isOpen)
                .toList();
    }

    /**
     * Получить конкретную системную локацию города по её code
     * (например, мэрию или полицейский участок конкретного города).
     *
     * <p>Адресация по {@code code}, а не по {@link LocationType}: тип различает
     * лишь SYSTEM/DEFAULT/BUSINESS и не указывает, какая это локация.
     * Ожидается одна из констант {@link com.platform.chat.domain.location.enums.SystemLocationCode}.</p>
     */
    @Transactional(readOnly = true)
    public Location getSystemLocationByCode(Long cityId, String code) {
        return locationRepository.findByCityIdAndCode(cityId, code)
                .filter(l -> l.getType() == LocationType.SYSTEM)
                .orElseThrow(() -> new RuntimeException(
                        "Системная локация " + code + " в городе " + cityId + " не найдена"
                ));
    }
}