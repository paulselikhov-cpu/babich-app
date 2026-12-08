package com.platform.chat.features.shop.repository;

import com.platform.chat.features.shop.entity.LocationItem;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface LocationItemRepository extends JpaRepository<LocationItem, Long> {
    @EntityGraph(attributePaths = "catalogItem")
    List<LocationItem> findByLocationIdOrderById(Long locationId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @EntityGraph(attributePaths = "catalogItem")
    List<LocationItem> findAllByLocationIdOrderById(Long locationId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<LocationItem> findByLocationIdAndCatalogItemId(Long locationId, Long catalogItemId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT item FROM LocationItem item
            JOIN FETCH item.catalogItem
            WHERE item.location.id = :locationId
              AND item.id IN :itemIds
            ORDER BY item.id
            """)
    List<LocationItem> findAllByLocationIdAndIdsForUpdate(
            @Param("locationId") Long locationId,
            @Param("itemIds") Collection<Long> itemIds
    );
}
