package com.platform.chat.features.shop.service;

import com.platform.chat.features.shop.entity.CatalogItemType;
import com.platform.chat.features.shop.repository.CatalogItemRepository;
import com.platform.chat.features.shop.repository.UserItemRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.modulith.NamedInterface;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@NamedInterface("breadDistribution")
@RequiredArgsConstructor
public class BreadDistribution {
    private final CatalogItemRepository catalog;
    private final UserItemRepository inventory;

    @Transactional(propagation = Propagation.MANDATORY)
    public void grantToResidents(Long cityId, int quantity) {
        var bread = catalog.findByCode("bread").filter(item -> item.getType() == CatalogItemType.FOOD)
                .orElseThrow(() -> new IllegalStateException("В каталоге не найден хлеб"));
        inventory.grantItemToCityResidentsExceptMayor(cityId, bread.getId(), quantity);
    }
}
