package com.platform.chat.features.shop.repository;

import com.platform.chat.features.shop.entity.CatalogItem;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface CatalogItemRepository extends JpaRepository<CatalogItem, Long> {
    List<CatalogItem> findAllByOrderByNameAsc();

    java.util.Optional<CatalogItem> findByCode(String code);
}
