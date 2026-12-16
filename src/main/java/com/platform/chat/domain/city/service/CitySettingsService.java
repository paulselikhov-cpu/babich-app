package com.platform.chat.domain.city.service;

import com.platform.chat.domain.city.dto.CitySettingsDto;
import com.platform.chat.domain.city.entity.City;
import com.platform.chat.domain.city.entity.CitySettings;
import com.platform.chat.domain.city.repository.CityRepository;
import com.platform.chat.domain.city.repository.CitySettingsRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Сервис настроек города (редактируются администратором через панель).
 * Строка создаётся при первом обращении/при инициализации города; дефолты лежат
 * в полях сущности {@link CitySettings}, отдельного конфига нет.
 */
@Service
@RequiredArgsConstructor
public class CitySettingsService {

    private final CitySettingsRepository settingsRepository;
    private final CityRepository cityRepository;

    /**
     * Проставить строку настроек для города, если её ещё нет.
     * Возвращает существующую или новую (со значениями по умолчанию).
     */
    @Transactional
    public CitySettings getOrCreate(Long cityId) {
        return settingsRepository.findByCityId(cityId)
                .orElseGet(() -> {
                    City city = cityRepository.findByIdForUpdate(cityId)
                            .orElseThrow(() -> new RuntimeException("Город не найден: " + cityId));
                    return settingsRepository.findByCityId(cityId)
                            .orElseGet(() -> {
                                CitySettings settings = new CitySettings();
                                settings.setCity(city);
                                return settingsRepository.save(settings);
                            });
                });
    }

    /** Текущие настройки города для админской панели и внешних модулей. */
    @Transactional
    public CitySettingsDto getSettings(Long cityId) {
        CitySettings s = getOrCreate(cityId);
        return toDto(s);
    }

    /** Обновить настройки города из админской панели. */
    @Transactional
    public CitySettingsDto updateSettings(Long cityId, CitySettingsDto dto) {
        if (dto == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Настройки города не заданы");
        }
        CitySettings s = getOrCreate(cityId);
        s.setElectionDurationHours(dto.electionDurationHours());
        s.setElectionAliveWindowDays(dto.electionAliveWindowDays());
        s.setElectionQuorumPercent(dto.electionQuorumPercent());
        s.setElectionMaxCandidates(dto.electionMaxCandidates());
        s.setRecallDurationHours(dto.recallDurationHours());
        s.setRecallAliveWindowDays(dto.recallAliveWindowDays());
        s.setRecallQuorumPercent(dto.recallQuorumPercent());
        s.setShopUnlockCost(dto.shopUnlockCost());
        s.setShopTaxPercent(dto.shopTaxPercent());
        s.setShopTaxCooldownHours(dto.shopTaxCooldownHours());
        s.setWarehouseUnlockCost(dto.warehouseUnlockCost());
        s.setWarehouseUnlockRequiredLevel(dto.warehouseUnlockRequiredLevel());
        s.setWarehouseRestockBatchSize(dto.warehouseRestockBatchSize());
        s.setWarehouseRestockCostPercent(dto.warehouseRestockCostPercent());
        s.setBreadRewardQuantity(dto.breadRewardQuantity());
        s.setBreadRewardXp(dto.breadRewardXp());
        s.setBreadRewardActivityPercent(dto.breadRewardActivityPercent());
        s.setBreadCooldownHours(dto.breadCooldownHours());
        return toDto(settingsRepository.save(s));
    }

    private CitySettingsDto toDto(CitySettings s) {
        return new CitySettingsDto(
                s.getElectionDurationHours(),
                s.getElectionAliveWindowDays(),
                s.getElectionQuorumPercent(),
                s.getElectionMaxCandidates(),
                s.getRecallDurationHours(),
                s.getRecallAliveWindowDays(),
                s.getRecallQuorumPercent(),
                s.getShopUnlockCost(),
                s.getShopTaxPercent(),
                s.getShopTaxCooldownHours(),
                s.getWarehouseUnlockCost(),
                s.getWarehouseUnlockRequiredLevel(),
                s.getWarehouseRestockBatchSize(),
                s.getWarehouseRestockCostPercent(),
                s.getBreadRewardQuantity(),
                s.getBreadRewardXp(),
                s.getBreadRewardActivityPercent(),
                s.getBreadCooldownHours()
        );
    }
}
