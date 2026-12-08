package com.platform.chat.features.mayorEngine.repository;

import com.platform.chat.features.mayorEngine.entity.DistrictTaskTemplate;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface DistrictTaskTemplateRepository extends JpaRepository<DistrictTaskTemplate, Long> {

    List<DistrictTaskTemplate> findByLevelNumberOrderByIdAsc(Integer levelNumber);

    List<DistrictTaskTemplate> findAllByOrderByLevelNumberAscIdAsc();
}
