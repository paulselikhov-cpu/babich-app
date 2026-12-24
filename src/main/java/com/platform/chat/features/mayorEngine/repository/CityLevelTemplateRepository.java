package com.platform.chat.features.mayorEngine.repository;

import com.platform.chat.features.mayorEngine.entity.CityLevelTemplate;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface CityLevelTemplateRepository extends JpaRepository<CityLevelTemplate, Integer> {

    List<CityLevelTemplate> findAllByOrderByLevelNumberAsc();

    Optional<CityLevelTemplate> findByLevelNumber(Integer levelNumber);

    Optional<CityLevelTemplate> findFirstByOrderByLevelNumberDesc();
}
