package com.platform.chat.domain.worldMap;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface PlaceRepository extends JpaRepository<Place, Long> {
    List<Place> findAllByDistrictId(Long districtId);

    Optional<Place> findByDistrictIdAndLayoutKey(Long districtId, String layoutKey);

    Optional<Place> findByIdAndDistrictId(Long id, Long districtId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM Place p WHERE p.id = :id AND p.district.id = :districtId")
    Optional<Place> lockInDistrict(@Param("id") Long id, @Param("districtId") Long districtId);
}
