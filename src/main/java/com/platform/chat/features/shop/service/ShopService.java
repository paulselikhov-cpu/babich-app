package com.platform.chat.features.shop.service;

import com.platform.chat.domain.chatUser.entity.ChatUser;
import com.platform.chat.domain.chatUser.enums.ChatRole;
import com.platform.chat.domain.location.service.LocationRoles;
import com.platform.chat.domain.chatUser.repository.ChatUserRepository;
import com.platform.chat.domain.location.entity.Location;
import com.platform.chat.domain.location.enums.LocationType;
import com.platform.chat.domain.location.enums.SystemLocationCode;
import com.platform.chat.domain.location.repository.LocationRepository;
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
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.*;
import com.platform.chat.domain.location.enums.LocationLevel;

@Service
@RequiredArgsConstructor
public class ShopService {
    private static final String BREAD = "bread";
    private static final long SYSTEM_BREAD_PRICE = 3;
    private static final int DAILY_BREAD_LIMIT = 5;
    private static final long SHELF_PRICE = 50;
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

    public enum Upgrade { SHELF, PRODUCT }
    public record ShelfOption(long catalogItemId, String name, String image, Long price, long basePrice,
                              int requiredLevel, boolean owned, boolean fixed, int slot, long stock, long unitCost) {}
    public record ShelfOverview(int level, List<Integer> shelfLevels, int purchased, long shelfCost,
                                long productCost, List<ShelfOption> items, List<Integer> capacities, long expansionCost) {
        boolean available(Upgrade kind, long target) {
            return switch (kind) {
                case SHELF -> target == purchased + 1 && target <= shelfLevels.size()
                        && shelfLevels.get((int) target - 1) <= level;
                case PRODUCT -> items.stream().anyMatch(item -> item.catalogItemId() == target && !item.owned()
                        && !item.fixed() && item.requiredLevel() <= level);
            };
        }
    }

    private static final long PRODUCT_COST = 10;

    static int productLevel(String code) {
        return switch (code) {
            case "bread", "water" -> 1;
            case "apple" -> 2;
            case "milk" -> 3;
            case "cheese" -> 4;
            default -> LocationLevel.maxPurchasableLevel();
        };
    }

    @Transactional(readOnly = true)
    public ShelfOverview shelves(Long locationId, Long actorId) {
        Location shop = requireMarketLocation(locationId);
        requireShopManager(shop, requireCharacter(actorId));
        var rows = locationItemRepository.findByLocationIdOrderById(locationId);
        var layout = new ShelfLayout(shop.getUpgrades(), rows);
        Map<Long, LocationItem> installed = new LinkedHashMap<>();
        rows.forEach(item -> installed.put(item.getCatalogItem().getId(), item));
        var options = new LinkedHashMap<Long, ShelfOption>();
        for (var item : catalogItemRepository.findAllByOrderByNameAsc()) {
            boolean fixed = SystemLocationCode.GENERAL_MARKET.equals(shop.getCode()) && BREAD.equals(item.getCode());
            boolean owned = installed.containsKey(item.getId()) || shop.getUpgrades().contains("product:" + item.getId());
            var row = installed.get(item.getId());
            options.put(item.getId(), new ShelfOption(item.getId(), item.getName(), item.getImage(),
                    row == null ? null : price(row), item.getBasePrice(), productLevel(item.getCode()), owned, fixed,
                    layout.slot(item.getId()), row == null ? 0 : row.getStock(), unitCost(item)));
        }
        List<ShelfOption> items = new ArrayList<>();
        installed.keySet().forEach(id -> items.add(options.remove(id)));
        items.addAll(options.values().stream().sorted(Comparator.comparingInt(ShelfOption::requiredLevel)).toList());
        int purchased = layout.purchasedCount(rows.size());
        int max = LocationLevel.maxPurchasableLevel();
        var levels = java.util.stream.IntStream.rangeClosed(1, items.size())
                .map(slot -> Math.min(slot, max)).boxed().toList();
        return new ShelfOverview(shop.getLocationLevel(), levels, purchased, SHELF_PRICE, PRODUCT_COST, items,
                java.util.stream.IntStream.rangeClosed(1, purchased).map(layout::capacity).boxed().toList(), ShelfLayout.COST);
    }

    @Transactional
    public ShelfOverview buy(Long locationId, Long actorId, Upgrade kind, long target, long expectedCost, UUID requestId) {
        return commands.execute(actorId, requestId, "shop:buy:" + locationId + ":" + kind + ":" + target + ":" + expectedCost,
                ShelfOverview.class, actor -> {
            var shop = locationRepository.lockById(locationId).orElseThrow();
            var state = shelves(locationId, actorId);
            boolean shelf = kind == Upgrade.SHELF;
            long cost = shelf ? SHELF_PRICE : PRODUCT_COST;
            if (!state.available(kind, target) || expectedCost != cost) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Улучшение недоступно или цена изменилась");
            }
            ledger.move(shop.getCity().getId(), CoinUpdateReason.LOCATION_IMPROVEMENT, locationId,
                    Map.of(shop.getWallet().getId(), -cost));
            shop.getUpgrades().add((shelf ? "shelf:" : "product:") + target);
            return shelves(locationId, actorId);
        });
    }

    @Transactional
    public ShelfOverview configureShelf(Long locationId, Long actorId, Long catalogItemId, int slot, Long previous, long price,
                                        long expectedCost, UUID requestId) {
        return commands.execute(actorId, requestId,
                "shop:shelf:" + slot + ":" + previous + ":" + locationId + ":" + catalogItemId + ":" + price + ":" + expectedCost,
                ShelfOverview.class, actor -> {
            Location shop = locationRepository.lockById(locationId).orElseThrow();
            requireMarketLocation(locationId);
            requireShopManager(shop, actor);
            CatalogItem catalog = catalogItemRepository.findById(catalogItemId).orElseThrow();
            if (price <= 0 || (SystemLocationCode.GENERAL_MARKET.equals(shop.getCode()) && BREAD.equals(catalog.getCode()))) {
                throw new IllegalArgumentException("Нельзя изменить эту цену");
            }
            var rows = locationItemRepository.findByLocationIdOrderById(locationId);
            var layout = new ShelfLayout(shop.getUpgrades(), rows);
            var current = rows.stream().filter(row -> layout.slot(row.getCatalogItem().getId()) == slot)
                    .findFirst().orElse(null);
            Long currentId = current == null ? null : current.getCatalogItem().getId();
            if (expectedCost != 0 || slot < 1 || slot > layout.purchasedCount(rows.size())
                    || !java.util.Objects.equals(currentId, previous)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Полка изменилась");
            }
            LocationItem shelf = current;
            if (!catalogItemId.equals(currentId)) {
                if (layout.slot(catalogItemId) != 0 || !shop.getUpgrades().contains("product:" + catalogItemId)
                        || current != null && (isSystemBread(current) || current.getStock() != 0)) {
                    throw new ResponseStatusException(HttpStatus.CONFLICT, "Нужны пустая полка и открытый товар");
                }
                layout.place(slot, catalogItemId, currentId);
                // A stale cart must never purchase the replacement under the old item ID.
                if (current != null) locationItemRepository.delete(current);
                shelf = new LocationItem();
                shelf.setLocation(shop);
                shelf.setCatalogItem(catalog);
                shelf.setStock(0L);
            }
            shelf.setPrice(price);
            locationItemRepository.save(shelf);
            return shelves(locationId, actorId);
        });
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
        return locationItemRepository.findByLocationIdOrderById(locationId).stream()
                .map(item -> toShopItemResponse(item, character))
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
                stock.stream().map(item -> toShopItemResponse(item, character)).toList());
    }

    @Transactional
    public ShopItemResponse restock(Long locationId, Long characterId, ShopRestockRequest request) {
        locationRepository.lockById(locationId).orElseThrow();
        Location shop = requireMarketLocation(locationId);
        ChatUser character = requireCharacter(characterId);
        if (character.getRole() != ChatRole.ADMIN) {
            throw new AccessDeniedException(
                    "Ручное изменение остатков магазина доступно только администраторам");
        }

        CatalogItem catalogItem = catalogItemRepository.findById(request.catalogItemId())
                .orElseThrow(() -> new IllegalArgumentException("Товар каталога не найден"));
        if (SystemLocationCode.GENERAL_MARKET.equals(shop.getCode()) && BREAD.equals(catalogItem.getCode())) {
            throw new IllegalArgumentException("Цена и запас системного хлеба фиксированы");
        }
        LocationItem item = locationItemRepository.findByLocationIdAndCatalogItemId(locationId, catalogItem.getId())
                .orElseGet(() -> {
                    LocationItem newItem = new LocationItem();
                    newItem.setLocation(shop);
                    newItem.setCatalogItem(catalogItem);
                    newItem.setStock(0L);
                    return newItem;
                });

        var rows = locationItemRepository.findByLocationIdOrderById(locationId);
        var layout = new ShelfLayout(shop.getUpgrades(), rows);
        int slot = layout.slot(catalogItem.getId());
        if (addExact(item.getStock(), request.quantity()) > layout.capacity(slot == 0 ? rows.size() + 1 : slot)) {
            throw new IllegalArgumentException("Превышена вместимость полки");
        }
        item.setStock(addExact(item.getStock(), request.quantity()));
        item.setPrice(request.unitPrice());
        return toShopItemResponse(locationItemRepository.save(item), character);
    }

    public enum Operation { BUY, SELL, EXPAND }
    public record ShelfCommand(@jakarta.validation.constraints.NotNull UUID requestId,
                               @jakarta.validation.constraints.NotNull Operation operation,
                               @jakarta.validation.constraints.Positive int slot,
                               Long catalogItemId, int quantity, long expectedCost) {}

    @Transactional
    public ShelfOverview operate(Long locationId, Long actorId, ShelfCommand request) {
        return commands.execute(actorId, request.requestId(), "shop:operate:" + locationId + ":" + request,
                ShelfOverview.class, actor -> {
            var shop = locationRepository.lockById(locationId).orElseThrow();
            requireMarketLocation(locationId);
            requireShopManager(shop, actor);
            var rows = locationItemRepository.findByLocationIdOrderById(locationId);
            var layout = new ShelfLayout(shop.getUpgrades(), rows);
            int slot = request.slot();
            var row = rows.stream().filter(item -> layout.slot(item.getCatalogItem().getId()) == slot)
                    .findFirst().orElse(null);
            if (!java.util.Objects.equals(row == null ? null : row.getCatalogItem().getId(), request.catalogItemId())
                    || row != null && isSystemBread(row)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Проверьте товар на полке");
            }
            int quantity = request.quantity();
            long delta;
            CoinUpdateReason reason;
            if (request.operation() == Operation.EXPAND) {
                layout.expand(slot, quantity, request.expectedCost());
                delta = -ShelfLayout.COST;
                reason = CoinUpdateReason.LOCATION_IMPROVEMENT;
            } else {
                if (row == null || quantity < 1 || quantity > ShelfLayout.MAX) {
                    throw new IllegalArgumentException("Проверьте количество товара");
                }
                long cost = unitCost(row.getCatalogItem());
                long total = multiplyExact(cost, quantity);
                boolean buying = request.operation() == Operation.BUY;
                if (request.expectedCost() != total || (buying ? row.getStock() + quantity > layout.capacity(slot)
                        : row.getStock() < quantity)) {
                    throw new ResponseStatusException(HttpStatus.CONFLICT, "Проверьте стоимость и остаток на полке");
                }
                if (buying) stockLots.save(new StockLot(row, quantity, cost));
                else consumeLots(row.getId(), quantity);
                row.setStock(row.getStock() + (buying ? quantity : -quantity));
                delta = buying ? -total : total;
                reason = CoinUpdateReason.SHOP_RESTOCK;
            }
            ledger.move(shop.getCity().getId(), reason, locationId, Map.of(shop.getWallet().getId(), delta));
            return shelves(locationId, actorId);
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
        boolean privateShop = location.getType() == LocationType.BUSINESS && location.getTemplate() != null
                && "BUSINESS_KIOSK".equals(location.getTemplate().getCode());
        if (!systemShop && !privateShop) {
            throw new IllegalArgumentException("Указанная локация не является магазином");
        }
        if (!location.isOpen()) {
            throw new AccessDeniedException("Магазин города ещё не открыт");
        }
        return location;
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

    private void requireShopManager(Location shop, ChatUser character) {
        if (!shop.getCity().getId().equals(character.getCityId())
                || !roles.isDirector(shop, character.getId())) {
            throw new AccessDeniedException("Управлять магазином может только директор");
        }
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

    private ShopItemResponse toShopItemResponse(LocationItem item, ChatUser character) {
        CatalogItem catalogItem = item.getCatalogItem();
        Food food = foodDetails(catalogItem);
        boolean unlimited = isSystemBread(item);
        LocalDate day = LocalDate.now(ZoneOffset.UTC);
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
                unlimited ? day.plusDays(1).atStartOfDay().toInstant(ZoneOffset.UTC) : null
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
