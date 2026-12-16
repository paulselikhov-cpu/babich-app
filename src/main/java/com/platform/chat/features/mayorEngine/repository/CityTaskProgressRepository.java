package com.platform.chat.features.mayorEngine.repository;

import com.platform.chat.features.mayorEngine.entity.CityTaskProgress;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface CityTaskProgressRepository extends JpaRepository<CityTaskProgress, Long> {

    List<CityTaskProgress> findByCityIdAndTaskTemplateIdOrderByCycleNumberDesc(
            Long cityId,
            Long taskTemplateId
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT p FROM CityTaskProgress p
            WHERE p.cityId = :cityId AND p.taskTemplateId = :taskTemplateId
            ORDER BY p.cycleNumber DESC
            """)
    List<CityTaskProgress> findByCityAndTemplateForUpdate(
            @Param("cityId") Long cityId,
            @Param("taskTemplateId") Long taskTemplateId
    );

    List<CityTaskProgress> findByCityId(Long cityId);

    boolean existsByCityIdAndTaskTemplateIdAndCycleNumber(
            Long cityId,
            Long taskTemplateId,
            Integer cycleNumber
    );
}
