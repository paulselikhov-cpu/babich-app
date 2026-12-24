package com.platform.chat.features.shop.service;

import com.platform.chat.domain.chatUser.entity.ChatUser;
import com.platform.chat.domain.city.entity.City;
import com.platform.chat.domain.location.entity.Location;
import com.platform.chat.domain.location.enums.LocationType;
import com.platform.chat.domain.location.enums.LocationUserRole;
import com.platform.chat.domain.location.enums.SystemLocationCode;
import com.platform.chat.domain.location.repository.LocationRepository;
import com.platform.chat.domain.location.service.LocationRoles;
import com.platform.chat.domain.wallet.entity.Wallet;
import com.platform.chat.engines.economy.service.EconomyCommands;
import com.platform.chat.engines.economy.service.WalletLedger;
import com.platform.chat.engines.transactionLog.enums.CoinUpdateReason;
import com.platform.chat.features.shop.dto.ShopItemResponse;
import com.platform.chat.features.shop.dto.ShopRestockRequest;
import com.platform.chat.features.shop.entity.Food;
import com.platform.chat.features.shop.entity.FoodType;
import com.platform.chat.features.shop.entity.LocationItem;
import com.platform.chat.features.shop.entity.StockLot;
import com.platform.chat.features.shop.repository.LocationItemRepository;
import com.platform.chat.features.shop.repository.StockLotRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ShopRestockTest {
    private static final long SHOP_ID = 9L;
    private static final long ACTOR_ID = 7L;
    private static final long ITEM_ID = 4L;
    private static final long CITY_ID = 2L;
    private static final long WALLET_ID = 3L;

    @Mock private LocationRoles roles;
    @Mock private LocationRepository locations;
    @Mock private LocationItemRepository items;
    @Mock private StockLotRepository lots;
    @Mock private EconomyCommands commands;
    @Mock private WalletLedger ledger;
    @Spy private Wallet wallet = Wallet.locationWallet();
    @InjectMocks private ShopService service;

    private final Location shop = new Location();
    private final LocationItem item = new LocationItem();

    @BeforeEach
    void market() {
        var actor = new ChatUser();
        actor.setId(ACTOR_ID);
        actor.setCityId(CITY_ID);
        var city = new City();
        city.setId(CITY_ID);
        shop.setId(SHOP_ID);
        shop.setCode(SystemLocationCode.GENERAL_MARKET);
        shop.setType(LocationType.SYSTEM);
        shop.setCity(city);
        shop.setWallet(wallet);
        shop.setOpen(true);

        when(locations.lockById(SHOP_ID)).thenReturn(Optional.of(shop));
        when(locations.findById(SHOP_ID)).thenReturn(Optional.of(shop));
        when(commands.execute(eq(ACTOR_ID), any(UUID.class), anyString(), eq(ShopItemResponse.class), any()))
                .thenAnswer(call -> call.<Function<ChatUser, ShopItemResponse>>getArgument(4).apply(actor));
    }

    private void apple(long stock) {
        var apple = new Food();
        apple.setId(50L);
        apple.setCode("apple");
        apple.setName("Яблоко");
        apple.setBasePrice(9);
        apple.setFoodType(FoodType.VEGETABLE);
        apple.setEnergy(5);
        item.setId(ITEM_ID);
        item.setLocation(shop);
        item.setCatalogItem(apple);
        item.setPrice(10L);
        item.setStock(stock);
        when(items.findByIdAndLocationId(ITEM_ID, SHOP_ID)).thenReturn(Optional.of(item));
    }

    private ShopItemResponse restock(long expectedCost) {
        return service.restock(SHOP_ID, ACTOR_ID, new ShopRestockRequest(UUID.randomUUID(), ITEM_ID, 3, expectedCost));
    }

    @ParameterizedTest
    @EnumSource(value = LocationUserRole.class, names = {"EMPLOYEE", "DIRECTOR"})
    void chargesTheStoreAndRecordsTheWholesaleLot(LocationUserRole role) {
        when(roles.role(shop, ACTOR_ID)).thenReturn(role);
        when(wallet.getId()).thenReturn(WALLET_ID);
        apple(0);

        assertThat(restock(15).stock()).isEqualTo(3L);
        verify(ledger).move(CITY_ID, CoinUpdateReason.SHOP_RESTOCK, SHOP_ID, Map.of(WALLET_ID, -15L));
        var lot = ArgumentCaptor.forClass(StockLot.class);
        verify(lots).save(lot.capture());
        assertThat(lot.getValue().getUnitCost()).isEqualTo(5);
        assertThat(lot.getValue().getQuantity()).isEqualTo(3);

        assertThatThrownBy(() -> restock(15)).isInstanceOf(ResponseStatusException.class);
        verifyNoMoreInteractions(ledger, lots);
    }

    @Test
    void visitorCannotRestock() {
        assertThatThrownBy(() -> restock(15)).isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(items, ledger, lots);
    }

    @Test
    void changedCostLeavesTheStockAndWalletUntouched() {
        when(roles.role(shop, ACTOR_ID)).thenReturn(LocationUserRole.EMPLOYEE);
        apple(0);

        assertThatThrownBy(() -> restock(12)).isInstanceOf(ResponseStatusException.class);
        assertThat(item.getStock()).isZero();
        verifyNoInteractions(ledger, lots);
    }
}
