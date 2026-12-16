package com.platform.chat.features.mayorEngine.repository;

import com.platform.chat.features.mayorEngine.entity.CityTaskTemplate;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface CityTaskTemplateRepository extends JpaRepository<CityTaskTemplate, Long> {

    List<CityTaskTemplate> findByLevelNumberOrderByIdAsc(Integer levelNumber);

    List<CityTaskTemplate> findAllByOrderByLevelNumberAscIdAsc();
}
