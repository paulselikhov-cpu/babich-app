package com.platform.chat.features.shop.service;

import com.platform.chat.domain.chatUser.entity.ChatUser;
import com.platform.chat.domain.chatUser.enums.ChatRole;
import com.platform.chat.domain.chatUser.enums.SystemRoleType;
import com.platform.chat.domain.chatUser.repository.ChatUserRepository;
import com.platform.chat.domain.location.entity.Location;
import com.platform.chat.domain.location.entity.LocationUser;
import com.platform.chat.domain.location.enums.LocationType;
import com.platform.chat.domain.location.enums.SystemLocationCode;
import com.platform.chat.domain.location.repository.LocationRepository;
import com.platform.chat.domain.location.repository.LocationUserRepository;
import com.platform.chat.engines.domainEvent.events.CharacterUpdatedEvent;
import com.platform.chat.engines.domainEvent.events.ItemPurchasedEvent;
import com.platform.chat.engines.domainEvent.service.DomainEventPublisher;
import com.platform.chat.engines.economy.service.CoinService;
import com.platform.chat.engines.transactionLog.enums.CoinUpdateReason;
import com.platform.chat.domain.chatUser.service.EnergyService;
import com.platform.chat.features.shop.dto.CatalogItemResponse;
import com.platform.chat.features.shop.dto.ShopBalanceResponse;
import com.platform.chat.features.shop.dto.ShopItemResponse;
import com.platform.chat.features.shop.dto.ShopPurchaseLineRequest;
import com.platform.chat.features.shop.dto.ShopPurchaseRequest;
import com.platform.chat.features.shop.dto.ShopPurchaseResponse;
import com.platform.chat.features.shop.dto.ShopRestockRequest;
import com.platform.chat.features.shop.dto.UseInventoryItemResponse;
import com.platform.chat.features.shop.dto.UserInventoryItemResponse;
import com.platform.chat.features.shop.entity.CatalogItem;
import com.platform.chat.features.shop.entity.CatalogItemType;
import com.platform.chat.features.shop.entity.Food;
import com.platform.chat.features.shop.entity.LocationItem;
import com.platform.chat.features.shop.entity.LocationWallet;
import com.platform.chat.features.shop.entity.UserItem;
import com.platform.chat.features.shop.repository.CatalogItemRepository;
import com.platform.chat.features.shop.repository.LocationItemRepository;
import com.platform.chat.features.shop.repository.LocationWalletRepository;
import com.platform.chat.features.shop.repository.UserItemRepository;
import lombok.RequiredArgsConstructor;
import org.hibernate.Hibernate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

@Service
@RequiredArgsConstructor
public class ShopService {
    private final LocationRepository locationRepository;
    private final LocationUserRepository locationUserRepository;
    private final ChatUserRepository chatUserRepository;
    private final EnergyService energyService;
    private final CatalogItemRepository catalogItemRepository;
    private final LocationItemRepository locationItemRepository;
    private final UserItemRepository userItemRepository;
    private final LocationWalletRepository locationWalletRepository;
    private final CoinService coinService;
    private final DomainEventPublisher eventPublisher;

    @Transactional(readOnly = true)
    public List<CatalogItemResponse> getCatalog() {
        return catalogItemRepository.findAllByOrderByNameAsc().stream()
                .map(this::toCatalogResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<ShopItemResponse> getItems(Long locationId, Long characterId) {
        Location shop = requireMarketLocation(locationId);
        ChatUser character = requireCharacter(characterId);
        requireSameDistrict(shop, character);
        return locationItemRepository.findByLocationIdOrderById(locationId).stream()
                .map(this::toShopItemResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public ShopBalanceResponse getBalance(Long locationId, Long characterId) {
        Location shop = requireMarketLocation(locationId);
        ChatUser character = requireCharacter(characterId);
        requireSameDistrict(shop, character);
        return new ShopBalanceResponse(character.getId(), character.getCoinBalance());
    }

    @Transactional(readOnly = true)
    public List<UserInventoryItemResponse> getInventory(Long characterId) {
        requireCharacter(characterId);
        return userItemRepository.findByCharacterIdOrderByCatalogItemName(characterId).stream()
                .map(this::toInventoryResponse)
                .toList();
    }

    @Transactional
    public UseInventoryItemResponse useInventoryItem(Long characterId, Long catalogItemId) {
        chatUserRepository.findByIdForUpdate(characterId)
                .orElseThrow(() -> new IllegalArgumentException("Персонаж не найден"));
        UserItem inventoryItem = userItemRepository
                .findByCharacterIdAndCatalogItemId(characterId, catalogItemId)
                .orElseThrow(() -> new IllegalArgumentException("Предмет не найден в инвентаре"));

        Food food = foodDetails(inventoryItem.getCatalogItem());
        if (food == null) {
            throw new IllegalArgumentException("Этот предмет нельзя использовать");
        }
        if (inventoryItem.getQuantity() <= 0) {
            throw new IllegalStateException("Предмет отсутствует в инвентаре");
        }
        if (food.getEnergy() <= 0) {
            throw new IllegalStateException("Этот продукт не восстанавливает энергию");
        }

        int energyRestored = energyService.restoreEnergy(characterId, food.getEnergy());
        if (energyRestored == 0) {
            throw new IllegalStateException("Энергия уже максимальна");
        }

        long remainingQuantity = inventoryItem.getQuantity() - 1;
        if (remainingQuantity == 0) {
            userItemRepository.delete(inventoryItem);
        } else {
            inventoryItem.setQuantity(remainingQuantity);
            userItemRepository.save(inventoryItem);
        }

        eventPublisher.publish(new CharacterUpdatedEvent(characterId));
        return new UseInventoryItemResponse(
                catalogItemId,
                remainingQuantity,
                energyRestored,
                energyService.getCurrentEnergy(characterId)
        );
    }

    @Transactional
    public ShopPurchaseResponse purchase(Long locationId, Long characterId, ShopPurchaseRequest request) {
        Location shop = requireMarketLocation(locationId);
        ChatUser character = requireCharacter(characterId);
        requireSameDistrict(shop, character);

        Map<Long, Long> requestedQuantities = consolidate(request.items());
        List<LocationItem> stock = locationItemRepository.findAllByLocationIdAndIdsForUpdate(
                locationId, requestedQuantities.keySet());
        if (stock.size() != requestedQuantities.size()) {
            throw new IllegalArgumentException("Один или несколько товаров отсутствуют в магазине");
        }

        long totalAmount = 0;
        long itemCount = 0;
        for (LocationItem item : stock) {
            long quantity = requestedQuantities.get(item.getId());
            if (item.getStock() < quantity) {
                throw new IllegalArgumentException(
                        "Недостаточно товара «" + item.getCatalogItem().getName() + "» на складе");
            }
            itemCount = addExact(itemCount, quantity);
            totalAmount = addExact(totalAmount, multiplyExact(item.getPrice(), quantity));
        }

        coinService.takeCoins(characterId, totalAmount, CoinUpdateReason.SHOP_PURCHASE, locationId);

        List<Long> catalogItemIds = stock.stream().map(item -> item.getCatalogItem().getId()).toList();
        Map<Long, UserItem> inventory = new HashMap<>();
        userItemRepository.findByCharacterIdAndCatalogItemIdIn(characterId, catalogItemIds)
                .forEach(item -> inventory.put(item.getCatalogItem().getId(), item));

        List<UserItem> updatedInventory = new ArrayList<>();
        for (LocationItem item : stock) {
            long quantity = requestedQuantities.get(item.getId());
            item.setStock(item.getStock() - quantity);

            CatalogItem catalogItem = item.getCatalogItem();
            UserItem userItem = inventory.get(catalogItem.getId());
            if (userItem == null) {
                userItem = new UserItem();
                userItem.setCharacter(character);
                userItem.setCatalogItem(catalogItem);
                userItem.setQuantity(0L);
            }
            userItem.setQuantity(addExact(userItem.getQuantity(), quantity));
            updatedInventory.add(userItem);
        }

        LocationWallet wallet = locationWalletRepository.findByLocationIdForUpdate(locationId)
                .orElseGet(() -> createWallet(shop));
        wallet.setBalance(addExact(wallet.getBalance(), totalAmount));

        locationItemRepository.saveAll(stock);
        userItemRepository.saveAll(updatedInventory);
        locationWalletRepository.save(wallet);

        Long currentBalance = chatUserRepository.findCoinBalanceById(characterId)
                .orElseThrow(() -> new IllegalStateException("Баланс персонажа не найден"));
        eventPublisher.publish(new ItemPurchasedEvent(
                characterId, character.getDistrictId(), locationId, totalAmount, itemCount));
        eventPublisher.publish(new CharacterUpdatedEvent(characterId));

        return new ShopPurchaseResponse(
                totalAmount,
                currentBalance,
                stock.stream().map(this::toShopItemResponse).toList());
    }

    @Transactional
    public ShopItemResponse restock(Long locationId, Long characterId, ShopRestockRequest request) {
        Location shop = requireMarketLocation(locationId);
        ChatUser character = requireCharacter(characterId);
        requireRestockPermission(shop, character);

        CatalogItem catalogItem = catalogItemRepository.findById(request.catalogItemId())
                .orElseThrow(() -> new IllegalArgumentException("Товар каталога не найден"));
        LocationItem item = locationItemRepository.findByLocationIdAndCatalogItemId(locationId, catalogItem.getId())
                .orElseGet(() -> {
                    LocationItem newItem = new LocationItem();
                    newItem.setLocation(shop);
                    newItem.setCatalogItem(catalogItem);
                    newItem.setStock(0L);
                    return newItem;
                });

        item.setStock(addExact(item.getStock(), request.quantity()));
        item.setPrice(request.unitPrice());
        return toShopItemResponse(locationItemRepository.save(item));
    }

    private Map<Long, Long> consolidate(List<ShopPurchaseLineRequest> requestedItems) {
        Map<Long, Long> quantities = new TreeMap<>();
        for (ShopPurchaseLineRequest line : requestedItems) {
            quantities.merge(line.itemId(), line.quantity(), ShopService::addExact);
        }
        return quantities;
    }

    private Location requireMarketLocation(Long locationId) {
        Location location = locationRepository.findById(locationId)
                .orElseThrow(() -> new IllegalArgumentException("Локация не найдена"));
        if (location.getType() != LocationType.SYSTEM
                || !SystemLocationCode.GENERAL_MARKET.equals(location.getCode())) {
            throw new IllegalArgumentException("Указанная локация не является системным магазином");
        }
        return location;
    }

    private ChatUser requireCharacter(Long characterId) {
        return chatUserRepository.findById(characterId)
                .orElseThrow(() -> new IllegalArgumentException("Персонаж не найден"));
    }

    private void requireSameDistrict(Location shop, ChatUser character) {
        if (!shop.getDistrict().getId().equals(character.getDistrictId())) {
            throw new AccessDeniedException("Магазин находится в другом районе");
        }
    }

    private void requireRestockPermission(Location shop, ChatUser character) {
        if (character.getRole() == ChatRole.ADMIN) {
            return;
        }
        if (!shop.getDistrict().getId().equals(character.getDistrictId())) {
            throw new AccessDeniedException("Недостаточно прав для пополнения склада");
        }
        LocationUser member = locationUserRepository
                .findByLocationIdAndCharacterId(shop.getId(), character.getId())
                .orElse(null);
        if (member == null || (member.getSystemRole() != SystemRoleType.GENERAL_MARKET_DIRECTOR
                && member.getSystemRole() != SystemRoleType.GENERAL_MARKET_EMPLOYEE)) {
            throw new AccessDeniedException("Пополнять склад могут только директор и сотрудники магазина");
        }
    }

    private LocationWallet createWallet(Location shop) {
        LocationWallet wallet = new LocationWallet();
        wallet.setLocation(shop);
        wallet.setBalance(0L);
        return locationWalletRepository.save(wallet);
    }

    private ShopItemResponse toShopItemResponse(LocationItem item) {
        CatalogItem catalogItem = item.getCatalogItem();
        Food food = foodDetails(catalogItem);
        return new ShopItemResponse(
                item.getId(),
                catalogItem.getId(),
                catalogItem.getCode(),
                catalogItem.getName(),
                catalogItem.getType().name().toLowerCase(Locale.ROOT),
                food == null ? null : food.getFoodType().name().toLowerCase(Locale.ROOT),
                food == null ? null : food.getEnergy(),
                catalogItem.getImage(),
                item.getPrice(),
                item.getStock()
        );
    }

    private CatalogItemResponse toCatalogResponse(CatalogItem catalogItem) {
        Food food = foodDetails(catalogItem);
        return new CatalogItemResponse(
                catalogItem.getId(),
                catalogItem.getCode(),
                catalogItem.getName(),
                catalogItem.getType().name().toLowerCase(Locale.ROOT),
                food == null ? null : food.getFoodType().name().toLowerCase(Locale.ROOT),
                food == null ? null : food.getEnergy(),
                catalogItem.getImage()
        );
    }

    private UserInventoryItemResponse toInventoryResponse(UserItem item) {
        CatalogItem catalogItem = item.getCatalogItem();
        Food food = foodDetails(catalogItem);
        return new UserInventoryItemResponse(
                catalogItem.getId(),
                catalogItem.getCode(),
                catalogItem.getName(),
                catalogItem.getType().name().toLowerCase(Locale.ROOT),
                food == null ? null : food.getFoodType().name().toLowerCase(Locale.ROOT),
                food == null ? null : food.getEnergy(),
                catalogItem.getImage(),
                item.getQuantity()
        );
    }

    private Food foodDetails(CatalogItem catalogItem) {
        CatalogItem resolvedCatalogItem = (CatalogItem) Hibernate.unproxy(catalogItem);
        if (resolvedCatalogItem instanceof Food) {
            return (Food) resolvedCatalogItem;
        }
        if (resolvedCatalogItem.getType() == CatalogItemType.FOOD) {
            throw new IllegalStateException("Для товара FOOD не заданы характеристики продукта");
        }
        return null;
    }

    private static long addExact(long left, long right) {
        try {
            return Math.addExact(left, right);
        } catch (ArithmeticException ex) {
            throw new IllegalArgumentException("Сумма покупки превышает допустимое значение");
        }
    }

    private static long multiplyExact(long left, long right) {
        try {
            return Math.multiplyExact(left, right);
        } catch (ArithmeticException ex) {
            throw new IllegalArgumentException("Сумма покупки превышает допустимое значение");
        }
    }
}
