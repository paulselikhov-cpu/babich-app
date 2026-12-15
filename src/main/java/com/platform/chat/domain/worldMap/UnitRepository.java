package com.platform.chat.domain.worldMap;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface UnitRepository extends JpaRepository<Unit, Long> {
    List<Unit> findByEntranceIdOrderByNumber(Long entranceId);

    Optional<Unit> findByPlaceIdAndEntranceNumberAndNumber(Long placeId, int entranceNumber, int unitNumber);

    Optional<Unit> findByIdAndPlaceId(Long id, Long placeId);

    List<Unit> findByEntranceBuildingIdOrderByNumber(Long buildingId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT u FROM Unit u WHERE u.id = :id AND u.place.id = :placeId")
    Optional<Unit> lockInPlace(Long id, Long placeId);
}
