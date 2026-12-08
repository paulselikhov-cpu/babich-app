package com.platform.chat.domain.district.service;

import com.platform.chat.domain.district.dto.DistrictSettingsDto;
import com.platform.chat.domain.district.entity.District;
import com.platform.chat.domain.district.entity.DistrictSettings;
import com.platform.chat.domain.district.repository.DistrictRepository;
import com.platform.chat.domain.district.repository.DistrictSettingsRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Сервис настроек района (пер-районные, редактируются админом через панель).
 * Строка создаётся при первом обращении/при инициализации района; дефолты лежат
 * в полях сущности {@link DistrictSettings}, отдельного конфига нет.
 */
@Service
@RequiredArgsConstructor
public class DistrictSettingsService {

    private final DistrictSettingsRepository settingsRepository;
    private final DistrictRepository districtRepository;

    /**
     * Проставить строку настроек для района, если её ещё нет.
     * Возвращает существующую или новую (со значениями по умолчанию).
     */
    @Transactional
    public DistrictSettings getOrCreate(Long districtId) {
        return settingsRepository.findByDistrictId(districtId)
                .orElseGet(() -> {
                    District district = districtRepository.findByIdForUpdate(districtId)
                            .orElseThrow(() -> new RuntimeException("Район не найден: " + districtId));
                    return settingsRepository.findByDistrictId(districtId)
                            .orElseGet(() -> {
                                DistrictSettings settings = new DistrictSettings();
                                settings.setDistrict(district);
                                return settingsRepository.save(settings);
                            });
                });
    }

    /** Текущие настройки района для админской панели и внешних модулей. */
    @Transactional
    public DistrictSettingsDto getSettings(Long districtId) {
        DistrictSettings s = getOrCreate(districtId);
        return toDto(s);
    }

    /** Обновить настройки района из админской панели. */
    @Transactional
    public DistrictSettingsDto updateSettings(Long districtId, DistrictSettingsDto dto) {
        if (dto == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Настройки района не заданы");
        }
        DistrictSettings s = getOrCreate(districtId);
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

    private DistrictSettingsDto toDto(DistrictSettings s) {
        return new DistrictSettingsDto(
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
