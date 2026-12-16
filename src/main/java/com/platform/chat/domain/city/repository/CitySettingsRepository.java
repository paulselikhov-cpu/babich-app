package com.platform.chat.domain.city.repository;

import com.platform.chat.domain.city.entity.CitySettings;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface CitySettingsRepository extends JpaRepository<CitySettings, Long> {

    Optional<CitySettings> findByCityId(Long cityId);
}
