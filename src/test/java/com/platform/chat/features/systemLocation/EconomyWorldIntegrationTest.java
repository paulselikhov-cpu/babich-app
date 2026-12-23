package com.platform.chat.features.systemLocation;

import com.platform.chat.domain.chatUser.entity.ChatUser;
import com.platform.chat.domain.chatUser.enums.CivicRole;
import com.platform.chat.domain.chatUser.repository.ChatUserRepository;
import com.platform.chat.domain.city.repository.CityRepository;
import com.platform.chat.domain.location.enums.LocationType;
import com.platform.chat.domain.location.enums.SystemLocationCode;
import com.platform.chat.domain.location.repository.LocationRepository;
import com.platform.chat.domain.location.service.SystemLocationOwnershipService;
import com.platform.chat.domain.wallet.entity.Wallet;
import com.platform.chat.domain.wallet.port.WalletCorrectionPort;
import com.platform.chat.domain.worldMap.PlaceRepository;
import com.platform.chat.features.mayorEngine.service.MayorEngineService;
import com.platform.chat.features.shop.dto.ShopPurchaseLineRequest;
import com.platform.chat.features.shop.dto.ShopPurchaseRequest;
import com.platform.chat.features.shop.service.ShopService;
import com.platform.chat.features.systemLocation.service.CitySystemLocationService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Transactional
class EconomyWorldIntegrationTest {
    @Autowired private ChatUserRepository characters;
    @Autowired private CityRepository cities;
    @Autowired private LocationRepository locations;
    @Autowired private PlaceRepository places;
    @Autowired private SystemLocationOwnershipService ownership;
    @Autowired private WalletCorrectionPort correction;
    @Autowired private MayorEngineService development;
    @Autowired private CitySystemLocationService services;
    @Autowired private ShopService shopService;

    @Test
    void levelAndMintArePaidOnceAndOpeningPreservesOtherCells() {
        Long cityId = cities.findByCode("CENTRAL").orElseThrow().getId();
        assertThat(locations.findByCityIdAndType(cityId, LocationType.SYSTEM)).extracting(location -> location.getCode())
                .containsExactlyInAnyOrder(SystemLocationCode.CITY_HALL, SystemLocationCode.GENERAL_MARKET,
                        SystemLocationCode.LENIN_SQUARE);
        var hall = locations.findByCityIdAndCode(cityId, SystemLocationCode.CITY_HALL).orElseThrow();
        assertThat(hall.getWallet().getBalance()).isZero();
        ChatUser mayor = actor(cityId, 0, CivicRole.MAYOR);
        ownership.assignMayorOwnership(cityId, mayor);
        correction.setBalance(cityId, hall.getWallet().getId(), hall.getId(), 1000);
        Long placeId = places.findByCityIdAndLayoutKey(cityId, "aurora/industry/1").orElseThrow().getId();

        UUID upgrade = UUID.randomUUID();
        var increased = development.levelUp(cityId, mayor.getId(), 2, 500, upgrade);
        assertThat(development.levelUp(cityId, mayor.getId(), 2, 500, upgrade)).isEqualTo(increased);
        assertThat(locations.cityHallLevel(cityId)).isEqualTo(2);
        assertThat(services.mintOffer(cityId, mayor.getId(), placeId).cost()).isEqualTo(300);
        UUID opening = UUID.randomUUID();
        var mint = services.openMint(cityId, mayor.getId(), placeId, 300, opening);
        assertThat(services.openMint(cityId, mayor.getId(), placeId, 300, opening)).isEqualTo(mint);
        assertThat(hall.getWallet().getBalance()).isEqualTo(200);
        assertThat(development.getOverview(cityId).activity().percent()).isEqualTo(20);
        assertThat(locations.findByCityIdAndType(cityId, LocationType.SYSTEM)).hasSize(4);
    }

    @Test
    void systemBreadIsAlwaysStockedAndReplayDoesNotConsumeTheLimitAgain() {
        Long cityId = cities.findByCode("CENTRAL").orElseThrow().getId();
        var shop = locations.findByCityIdAndCode(cityId, SystemLocationCode.GENERAL_MARKET).orElseThrow();
        ChatUser buyer = actor(cityId, 20, CivicRole.CITIZEN);
        var bread = shopService.getItems(shop.getId(), buyer.getId()).getFirst();
        assertThat(bread.price()).isEqualTo(3);
        assertThat(bread.energy()).isEqualTo(20);
        assertThat(bread.stock()).isEqualTo(5);
        assertThat(bread.unlimitedStock()).isTrue();
        var request = new ShopPurchaseRequest(UUID.randomUUID(), List.of(new ShopPurchaseLineRequest(bread.itemId(), 5L)));
        var bought = shopService.purchase(shop.getId(), buyer.getId(), request);
        assertThat(shopService.purchase(shop.getId(), buyer.getId(), request)).isEqualTo(bought);
        assertThat(bought.coinBalance()).isEqualTo(5);
        assertThat(shop.getWallet().getBalance()).isEqualTo(15);
        assertThat(shopService.getItems(shop.getId(), buyer.getId()).getFirst().stock()).isZero();
    }

    private ChatUser actor(Long cityId, long balance, CivicRole role) {
        var actor = new ChatUser();
        var name = "economy-" + UUID.randomUUID();
        actor.setCityId(cityId);
        actor.setUserId(System.nanoTime());
        actor.setUsername(name);
        actor.setCharacterName(name);
        actor.setCivicRole(role);
        actor.setWallet(Wallet.userWallet(balance));
        return characters.save(actor);
    }
}
