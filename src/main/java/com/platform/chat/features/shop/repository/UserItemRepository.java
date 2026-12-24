package com.platform.chat.features.shop.repository;

import com.platform.chat.features.shop.entity.UserItem;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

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

}
