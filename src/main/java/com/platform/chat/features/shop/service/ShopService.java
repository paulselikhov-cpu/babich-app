package com.platform.chat.features.shop.service;

import com.platform.chat.domain.chatUser.entity.ChatUser;
import com.platform.chat.domain.location.service.LocationRoles;
import com.platform.chat.domain.chatUser.repository.ChatUserRepository;
import com.platform.chat.domain.location.entity.Location;
import com.platform.chat.domain.location.enums.LocationType;
import com.platform.chat.domain.location.enums.LocationUserRole;
import com.platform.chat.domain.location.enums.SystemLocationCode;
import com.platform.chat.domain.location.repository.LocationRepository;
import com.platform.chat.domain.location.service.LocationService.LocationCreated;
import com.platform.chat.engines.domainEvent.events.CharacterUpdatedEvent;
import com.platform.chat.engines.domainEvent.events.ItemPurchasedEvent;
import com.platform.chat.engines.domainEvent.service.DomainEventPublisher;
import com.platform.chat.engines.economy.service.CoinService;
import com.platform.chat.engines.economy.service.EconomyCommands;
import com.platform.chat.engines.economy.service.WalletLedger;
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
import com.platform.chat.features.shop.entity.StockLot;
import com.platform.chat.features.shop.entity.UserItem;
import com.platform.chat.features.shop.repository.CatalogItemRepository;
import com.platform.chat.features.shop.repository.LocationItemRepository;
import com.platform.chat.features.shop.repository.StockLotRepository;
import com.platform.chat.features.shop.repository.UserItemRepository;
import lombok.RequiredArgsConstructor;
import org.hibernate.Hibernate;
import org.springframework.context.event.EventListener;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.*;

@Service
@RequiredArgsConstructor
public class ShopService {
    private static final String BREAD = "bread";
    private static final long SYSTEM_BREAD_PRICE = 3;
    private static final int DAILY_BREAD_LIMIT = 5;
    private static final int MAX_RESTOCK_QUANTITY = 100;
    private final LocationRoles roles;
    private final LocationRepository locationRepository;
    private final ChatUserRepository chatUserRepository;
    private final EnergyService energyService;
    private final CatalogItemRepository catalogItemRepository;
    private final LocationItemRepository locationItemRepository;
    private final StockLotRepository stockLots;
    private final UserItemRepository userItemRepository;
    private final CoinService coinService;
    private final EconomyCommands commands;
    private final WalletLedger ledger;
    private final DomainEventPublisher eventPublisher;

    @EventListener
    public void createStorefront(LocationCreated event) {
        Location shop = event.location();
        if (!isPrivateShop(shop)) return;

        for (String code : List.of(BREAD, "apple")) {
            CatalogItem catalog = catalogItemRepository.findByCode(code).orElseThrow();
            LocationItem item = new LocationItem();
            item.setLocation(shop);
            item.setCatalogItem(catalog);
            item.setPrice(catalog.getBasePrice());
            item.setStock(0L);
            locationItemRepository.save(item);
        }
    }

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
        requireSameCity(shop, character);
        boolean canRestock = canRestock(shop, characterId);
        return locationItemRepository.findByLocationIdOrderById(locationId).stream()
                .map(item -> toShopItemResponse(item, character, canRestock))
                .toList();
    }

    @Transactional(readOnly = true)
    public ShopBalanceResponse getBalance(Long locationId, Long characterId) {
        Location shop = requireMarketLocation(locationId);
        ChatUser character = requireCharacter(characterId);
        requireSameCity(shop, character);
        return new ShopBalanceResponse(character.getId(), character.getWallet().getBalance());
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
        Map<Long, Long> quantities = consolidate(request.items());
        return commands.execute(characterId, request.requestId(), "shop:purchase:" + locationId + ":" + quantities,
                ShopPurchaseResponse.class, actor -> purchase(locationId, actor, quantities));
    }

    private ShopPurchaseResponse purchase(Long locationId, ChatUser character, Map<Long, Long> requestedQuantities) {
        locationItemAccess(locationId);
        Location shop = requireMarketLocation(locationId);
        Long characterId = character.getId();
        requireSameCity(shop, character);

        var bread = (SystemLocationCode.GENERAL_MARKET.equals(shop.getCode())
                ? locationItemRepository.findByLocationIdAndCatalogItemCode(locationId, BREAD)
                : Optional.<LocationItem>empty())
                .filter(item -> requestedQuantities.containsKey(item.getId()));
        var finiteIds = new TreeSet<>(requestedQuantities.keySet());
        bread.ifPresent(item -> finiteIds.remove(item.getId()));
        List<LocationItem> stock = new ArrayList<>();
        if (!finiteIds.isEmpty()) {
            stock.addAll(locationItemRepository.findAllByLocationIdAndIdsForUpdate(locationId, finiteIds));
        }
        bread.ifPresent(stock::add);
        if (stock.size() != requestedQuantities.size()) {
            throw new IllegalArgumentException("Один или несколько товаров отсутствуют в магазине");
        }

        long totalAmount = 0;
        long itemCount = 0;
        long purchaseCost = 0;
        LocalDate day = LocalDate.now(ZoneOffset.UTC);
        for (LocationItem item : stock) {
            long quantity = requestedQuantities.get(item.getId());
            if (isSystemBread(item)) {
                int remaining = breadRemaining(character, day);
                if (quantity > remaining) {
                    throw new IllegalArgumentException("Дневной лимит покупки хлеба превышен");
                }
                character.setSystemBreadPurchaseDate(day);
                character.setSystemBreadPurchased(DAILY_BREAD_LIMIT - remaining + (int) quantity);
            } else if (item.getStock() < quantity) {
                throw new IllegalArgumentException(
                        "Недостаточно товара «" + item.getCatalogItem().getName() + "» на складе");
            } else {
                purchaseCost = addExact(purchaseCost, consumeLots(item.getId(), quantity));
            }
            itemCount = addExact(itemCount, quantity);
            totalAmount = addExact(totalAmount, multiplyExact(price(item), quantity));
        }

        long currentBalance = coinService.payLocation(characterId, shop.getWallet().getId(), totalAmount, purchaseCost,
                CoinUpdateReason.SHOP_PURCHASE, locationId);

        List<Long> catalogItemIds = stock.stream().map(item -> item.getCatalogItem().getId()).toList();
        Map<Long, UserItem> inventory = new HashMap<>();
        userItemRepository.findByCharacterIdAndCatalogItemIdIn(characterId, catalogItemIds)
                .forEach(item -> inventory.put(item.getCatalogItem().getId(), item));

        List<UserItem> updatedInventory = new ArrayList<>();
        for (LocationItem item : stock) {
            long quantity = requestedQuantities.get(item.getId());
            if (!isSystemBread(item)) {
                item.setStock(item.getStock() - quantity);
            }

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

        userItemRepository.saveAll(updatedInventory);
        eventPublisher.publish(new ItemPurchasedEvent(
                characterId, character.getCityId(), locationId, totalAmount, itemCount));
        eventPublisher.publish(new CharacterUpdatedEvent(characterId));

        return new ShopPurchaseResponse(
                totalAmount,
                currentBalance,
                stock.stream().map(item -> toShopItemResponse(item, character, false)).toList());
    }

    @Transactional
    public ShopItemResponse restock(Long locationId, Long characterId, ShopRestockRequest request) {
        return commands.execute(characterId, request.requestId(), "shop:restock:" + locationId + ":" + request,
                ShopItemResponse.class, actor -> {
            // The exclusive location lock serializes replenishment with purchases and shop management.
            locationRepository.lockById(locationId).orElseThrow();
            Location shop = requireMarketLocation(locationId);
            requireSameCity(shop, actor);
            if (!canRestock(shop, actor.getId())) {
                throw new AccessDeniedException("Пополнять товары могут сотрудники и директор магазина");
            }
            LocationItem item = locationItemRepository.findByIdAndLocationId(request.itemId(), locationId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Товар отсутствует в магазине"));
            int quantity = request.quantity();
            if (quantity < 1 || quantity > MAX_RESTOCK_QUANTITY) {
                throw new IllegalArgumentException("Проверьте количество товара");
            }
            if (isSystemBread(item) || item.getStock() != 0) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Этот товар сейчас нельзя пополнить");
            }
            long cost = unitCost(item.getCatalogItem());
            long total = multiplyExact(cost, quantity);
            if (total != request.expectedCost()) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Стоимость пополнения изменилась");
            }
            ledger.move(shop.getCity().getId(), CoinUpdateReason.SHOP_RESTOCK, locationId,
                    Map.of(shop.getWallet().getId(), -total));
            stockLots.save(new StockLot(item, quantity, cost));
            item.setStock((long) quantity);
            return toShopItemResponse(item, actor, false);
        });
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
        boolean systemShop = location.getType() == LocationType.SYSTEM
                && SystemLocationCode.GENERAL_MARKET.equals(location.getCode());
        if (!systemShop && !isPrivateShop(location)) {
            throw new IllegalArgumentException("Указанная локация не является магазином");
        }
        if (!location.isOpen()) {
            throw new AccessDeniedException("Магазин города ещё не открыт");
        }
        return location;
    }

    private boolean isPrivateShop(Location location) {
        return location.getType() == LocationType.BUSINESS && location.getTemplate() != null
                && "BUSINESS_KIOSK".equals(location.getTemplate().getCode());
    }

    private void locationItemAccess(Long locationId) {
        locationRepository.lockForTrading(locationId)
                .orElseThrow(() -> new IllegalArgumentException("Магазин не найден"));
    }

    private ChatUser requireCharacter(Long characterId) {
        return chatUserRepository.findById(characterId)
                .orElseThrow(() -> new IllegalArgumentException("Персонаж не найден"));
    }

    private void requireSameCity(Location shop, ChatUser character) {
        if (!shop.getCity().getId().equals(character.getCityId())) {
            throw new AccessDeniedException("Магазин находится в другом городе");
        }
    }

    private boolean canRestock(Location shop, Long characterId) {
        var role = roles.role(shop, characterId);
        return role == LocationUserRole.EMPLOYEE || role == LocationUserRole.DIRECTOR
                || (role == LocationUserRole.OWNER && roles.isDirector(shop, characterId));
    }

    private long consumeLots(Long itemId, long quantity) {
        long cost = 0;
        for (StockLot lot : stockLots.findByItemIdOrderById(itemId)) {
            long sold = Math.min(lot.getQuantity(), quantity);
            cost = addExact(cost, multiplyExact(lot.getUnitCost(), sold));
            quantity -= sold;
            if (sold == lot.getQuantity()) stockLots.delete(lot);
            else lot.setQuantity(lot.getQuantity() - sold);
            if (quantity == 0) break;
        }
        return cost;
    }

    private long unitCost(CatalogItem item) {
        return item.getBasePrice() / 2 + item.getBasePrice() % 2;
    }

    private ShopItemResponse toShopItemResponse(LocationItem item, ChatUser character, boolean canRestock) {
        CatalogItem catalogItem = item.getCatalogItem();
        Food food = foodDetails(catalogItem);
        boolean unlimited = isSystemBread(item);
        LocalDate day = LocalDate.now(ZoneOffset.UTC);
        var restock = canRestock && !unlimited && item.getStock() == 0
                ? new ShopItemResponse.RestockOffer(unitCost(catalogItem), MAX_RESTOCK_QUANTITY) : null;
        return new ShopItemResponse(
                item.getId(),
                catalogItem.getId(),
                catalogItem.getCode(),
                catalogItem.getName(),
                catalogItem.getType().name().toLowerCase(Locale.ROOT),
                food == null ? null : food.getFoodType().name().toLowerCase(Locale.ROOT),
                food == null ? null : food.getEnergy(),
                catalogItem.getImage(),
                price(item),
                unlimited ? (long) breadRemaining(character, day) : item.getStock(),
                unlimited,
                unlimited ? day.plusDays(1).atStartOfDay().toInstant(ZoneOffset.UTC) : null,
                restock
        );
    }

    private boolean isSystemBread(LocationItem item) {
        return SystemLocationCode.GENERAL_MARKET.equals(item.getLocation().getCode())
                && BREAD.equals(item.getCatalogItem().getCode());
    }

    private long price(LocationItem item) {
        return isSystemBread(item) ? SYSTEM_BREAD_PRICE : item.getPrice();
    }

    private int breadRemaining(ChatUser character, LocalDate day) {
        return day.equals(character.getSystemBreadPurchaseDate())
                ? DAILY_BREAD_LIMIT - character.getSystemBreadPurchased()
                : DAILY_BREAD_LIMIT;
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
