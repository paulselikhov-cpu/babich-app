package com.platform.chat.features.mayorEngine.repository;

import com.platform.chat.features.mayorEngine.entity.DistrictTaskProgress;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface DistrictTaskProgressRepository extends JpaRepository<DistrictTaskProgress, Long> {

    List<DistrictTaskProgress> findByDistrictIdAndTaskTemplateIdOrderByCycleNumberDesc(
            Long districtId,
            Long taskTemplateId
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT p FROM DistrictTaskProgress p
            WHERE p.districtId = :districtId AND p.taskTemplateId = :taskTemplateId
            ORDER BY p.cycleNumber DESC
            """)
    List<DistrictTaskProgress> findByDistrictAndTemplateForUpdate(
            @Param("districtId") Long districtId,
            @Param("taskTemplateId") Long taskTemplateId
    );

    List<DistrictTaskProgress> findByDistrictId(Long districtId);

    boolean existsByDistrictIdAndTaskTemplateIdAndCycleNumber(
            Long districtId,
            Long taskTemplateId,
            Integer cycleNumber
    );
}
