package com.platform.chat.features.worldPurchase;

import com.platform.chat.domain.chatUser.entity.ChatUser;
import com.platform.chat.domain.chatUser.repository.ChatUserRepository;
import com.platform.chat.domain.city.entity.City;
import com.platform.chat.domain.location.entity.LocationTemplate;
import com.platform.chat.domain.location.port.LocationPaymentPort;
import com.platform.chat.domain.location.port.LocationVisitPolicy;
import com.platform.chat.domain.location.repository.LocationRepository;
import com.platform.chat.domain.location.repository.LocationTemplateRepository;
import com.platform.chat.domain.location.service.LocationService;
import com.platform.chat.domain.wallet.entity.Wallet;
import com.platform.chat.domain.wallet.repository.WalletRepository;
import com.platform.chat.domain.worldMap.BuildingRepository;
import com.platform.chat.domain.worldMap.MapLayout;
import com.platform.chat.domain.worldMap.MapLayoutCatalog;
import com.platform.chat.domain.worldMap.Place;
import com.platform.chat.domain.worldMap.PlaceRepository;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import org.mockito.Spy;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MapPurchaseServiceTest {
    @Mock private ChatUserRepository characters;
    @Mock private PlaceRepository places;
    @Mock private BuildingRepository buildings;
    @Mock private LocationRepository locations;
    @Mock private LocationTemplateRepository templates;
    @Mock private WalletRepository wallets;
    @Mock private LocationVisitPolicy visits;
    @Mock private LocationService locationService;
    @Mock private LocationPaymentPort payment;
    @Mock private PurchaseReceiptRepository receipts;
    @Mock private MapLayoutCatalog layout;
    @Mock private BusinessPermits permits;
    @Mock private Place place;
    @Spy private ObjectMapper json = new ObjectMapper();

    @InjectMocks private MapPurchaseService service;

    @org.junit.jupiter.api.Test
    void emptyInnerRingPlotIsReserved() {
        var actor = new ChatUser();
        actor.setCityId(2L);
        actor.setWallet(Wallet.userWallet(1000L));
        when(characters.findById(7L)).thenReturn(Optional.of(actor));
        when(places.findByIdAndCityId(9L, 2L)).thenReturn(Optional.of(place));
        when(place.getLayoutKey()).thenReturn("lot");
        when(layout.plot("lot")).thenReturn(new MapLayout.Plot("lot", "ring-0", "R1-02", null, null, List.of(), "node", null, null));
        assertThat(service.offers(7L, 9L, null).offers()).isEmpty();
        verifyNoInteractions(templates, buildings, payment);
    }

    @ParameterizedTest
    @CsvSource({"USER-5,Недостаточно монет", "BUSINESS-5,Предложение изменилось"})
    void refusesInvalidPurchaseWithoutCreatingOrCharging(String offerId, String reason) {
        var character = new ChatUser();
        character.setCityId(2L);
        var wallet = Wallet.userWallet(10L);
        ReflectionTestUtils.setField(wallet, "id", 3L);
        character.setWallet(wallet);
        var city = new City();
        city.setId(2L);
        var plot = new MapLayout.Plot("lot", "zone", "Address", null, null, List.of(), "node", null, null);
        var template = new LocationTemplate();
        template.setId(5L);
        template.setCode("HOUSE");
        template.setPriceCoin(100L);
        when(characters.findByIdForUpdate(7L)).thenReturn(Optional.of(character));
        when(places.lockInCity(9L, 2L)).thenReturn(Optional.of(place));
        when(place.getId()).thenReturn(9L);
        when(place.getLayoutKey()).thenReturn("lot");
        when(place.getCity()).thenReturn(city);
        when(layout.plot("lot")).thenReturn(plot);
        when(templates.findAll()).thenReturn(List.of(template));
        if (offerId.equals("USER-5")) {
            when(wallets.findByIdForUpdate(3L)).thenReturn(Optional.of(wallet));
        }

        var request = new MapPurchaseController.Purchase(9, null, offerId, "100", UUID.randomUUID(),
                "MY_HOME", "Мой дом", null, true, null, null);

        assertThatThrownBy(() -> service.purchase(7L, request))
                .isInstanceOfSatisfying(ResponseStatusException.class, error -> {
                    assertThat(error.getStatusCode().value()).isEqualTo(409);
                    assertThat(error.getReason()).isEqualTo(reason);
                });
        assertThat(wallet.getBalance()).isEqualTo(10L);
        verifyNoInteractions(locationService, payment);
    }
}
