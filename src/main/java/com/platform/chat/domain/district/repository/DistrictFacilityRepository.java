package com.platform.chat.domain.district.repository;

import com.platform.chat.domain.district.entity.DistrictFacility;
import com.platform.chat.domain.district.entity.DistrictFacilityType;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface DistrictFacilityRepository extends JpaRepository<DistrictFacility, Long> {

    Optional<DistrictFacility> findByDistrictIdAndFacilityType(Long districtId, DistrictFacilityType facilityType);

    Optional<DistrictFacility> findByDistrictIdAndFacilityTypeAndActiveTrue(
            Long districtId,
            DistrictFacilityType facilityType
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT facility FROM DistrictFacility facility
            WHERE facility.district.id = :districtId
              AND facility.facilityType = :facilityType
            """)
    Optional<DistrictFacility> findByDistrictIdAndFacilityTypeForUpdate(
            @Param("districtId") Long districtId,
            @Param("facilityType") DistrictFacilityType facilityType
    );

    boolean existsByDistrictIdAndFacilityTypeAndActiveTrue(Long districtId, DistrictFacilityType facilityType);

    List<DistrictFacility> findAllByDistrictIdAndActiveTrue(Long districtId);
}
