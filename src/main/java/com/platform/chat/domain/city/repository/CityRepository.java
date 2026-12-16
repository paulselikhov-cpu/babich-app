package com.platform.chat.domain.city.repository;

import com.platform.chat.domain.city.entity.City;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

@Repository
public interface CityRepository extends JpaRepository<City, Long> {
    
    /**
     * Найти город по уникальному коду
     */
    Optional<City> findByCode(String code);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT d FROM City d WHERE d.id = :id")
    Optional<City> findByIdForUpdate(@Param("id") Long id);
    
    /**
     * Получить все города с их системными локациями (JOIN FETCH для избежания LazyInitializationException)
     */
    @Query("SELECT DISTINCT d FROM City d LEFT JOIN FETCH d.systemLocations l LEFT JOIN FETCH l.wallet")
    List<City> findAllWithSystemLocations();
    
    /**
     * Получить город по ID с его системными локациями
     */
    @Query("SELECT d FROM City d LEFT JOIN FETCH d.systemLocations l LEFT JOIN FETCH l.wallet WHERE d.id = :id")
    Optional<City> findByIdWithSystemLocations(Long id);
}
