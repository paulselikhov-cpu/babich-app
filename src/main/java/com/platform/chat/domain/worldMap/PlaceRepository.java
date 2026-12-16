package com.platform.chat.domain.worldMap;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface PlaceRepository extends JpaRepository<Place, Long> {
    List<Place> findAllByCityId(Long cityId);

    Optional<Place> findByCityIdAndLayoutKey(Long cityId, String layoutKey);

    Optional<Place> findByIdAndCityId(Long id, Long cityId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM Place p WHERE p.id = :id AND p.city.id = :cityId")
    Optional<Place> lockInCity(@Param("id") Long id, @Param("cityId") Long cityId);
}
