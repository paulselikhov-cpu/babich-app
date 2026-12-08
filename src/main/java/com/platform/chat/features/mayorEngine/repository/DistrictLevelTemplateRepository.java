package com.platform.chat.features.mayorEngine.repository;

import com.platform.chat.features.mayorEngine.entity.DistrictLevelTemplate;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface DistrictLevelTemplateRepository extends JpaRepository<DistrictLevelTemplate, Integer> {

    List<DistrictLevelTemplate> findAllByOrderByLevelNumberAsc();

    Optional<DistrictLevelTemplate> findByLevelNumber(Integer levelNumber);
}
