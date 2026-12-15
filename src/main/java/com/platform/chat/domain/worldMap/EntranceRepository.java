package com.platform.chat.domain.worldMap;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface EntranceRepository extends JpaRepository<Entrance, Long> {
    List<Entrance> findByPlaceDistrictIdOrderByNumber(Long districtId);

    List<Entrance> findByBuildingIdOrderByNumber(Long buildingId);

    Optional<Entrance> findByIdAndPlaceDistrictId(Long id, Long districtId);
}
