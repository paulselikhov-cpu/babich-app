package com.platform.chat.features.tax;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.Collection;

interface TaxChargeRepository extends JpaRepository<TaxCharge, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select charge from TaxCharge charge where charge.id = :id")
    Optional<TaxCharge> lockById(Long id);

    @Query("""
            select charge from TaxCharge charge where charge.cityId = :cityId
            and exists (select l.id from Location l where l.id = charge.locationId and l.code <> 'CITY_HALL')
            and charge.locationId = coalesce(:locationId, charge.locationId)
            and charge.period = coalesce(:period, charge.period)
            and (:overdue = false or charge.dueAt <= :now)
            order by charge.period desc, charge.id desc
            """)
    Slice<TaxCharge> list(Long cityId, Long locationId, Instant period, boolean overdue, Instant now, Pageable pageable);

    Slice<TaxCharge> findByLocationIdOrderByPeriodDesc(Long locationId, Pageable pageable);

    long countByLocationIdAndDueAtLessThanEqual(Long locationId, Instant now);

    @Query("""
            select c.locationId from TaxCharge c, Location l
            where c.cityId = :cityId and c.dueAt <= :now and c.locationId in :locationIds
                and l.id = c.locationId and l.type = BUSINESS
            group by c.locationId having count(c) >= 3
            """)
    Set<Long> removableLocations(Long cityId, Collection<Long> locationIds, Instant now);

    void deleteByLocationId(Long locationId);
}
