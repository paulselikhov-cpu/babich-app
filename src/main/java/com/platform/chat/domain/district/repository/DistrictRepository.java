package com.platform.chat.domain.district.repository;

import com.platform.chat.domain.district.entity.District;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

@Repository
public interface DistrictRepository extends JpaRepository<District, Long> {
    
    /**
     * Найти район по уникальному коду
     */
    Optional<District> findByCode(String code);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT d FROM District d WHERE d.id = :id")
    Optional<District> findByIdForUpdate(@Param("id") Long id);
    
    /**
     * Получить все районы с их системными локациями (JOIN FETCH для избежания LazyInitializationException)
     */
    @Query("SELECT DISTINCT d FROM District d LEFT JOIN FETCH d.systemLocations l LEFT JOIN FETCH l.wallet")
    List<District> findAllWithSystemLocations();
    
    /**
     * Получить район по ID с его системными локациями
     */
    @Query("SELECT d FROM District d LEFT JOIN FETCH d.systemLocations l LEFT JOIN FETCH l.wallet WHERE d.id = :id")
    Optional<District> findByIdWithSystemLocations(Long id);
}
