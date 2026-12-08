package com.platform.chat.features.shop.repository;

import com.platform.chat.features.shop.entity.UserItem;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface UserItemRepository extends JpaRepository<UserItem, Long> {
    @EntityGraph(attributePaths = "catalogItem")
    List<UserItem> findByCharacterIdOrderByCatalogItemName(Long characterId);

    List<UserItem> findByCharacterIdAndCatalogItemIdIn(Long characterId, Collection<Long> catalogItemIds);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @EntityGraph(attributePaths = "catalogItem")
    Optional<UserItem> findByCharacterIdAndCatalogItemId(Long characterId, Long catalogItemId);

    @Modifying
    @Query(value = """
            INSERT INTO user_items (character_id, catalog_item_id, quantity)
            SELECT cu.id, :catalogItemId, :quantity
            FROM chat_users cu
            WHERE cu.district_id = :districtId
              AND COALESCE(cu.civic_role, 'CITIZEN') <> 'MAYOR'
            ON CONFLICT (character_id, catalog_item_id)
            DO UPDATE SET quantity = user_items.quantity + EXCLUDED.quantity
            """, nativeQuery = true)
    int grantItemToDistrictResidentsExceptMayor(
            @Param("districtId") Long districtId,
            @Param("catalogItemId") Long catalogItemId,
            @Param("quantity") long quantity
    );
}
