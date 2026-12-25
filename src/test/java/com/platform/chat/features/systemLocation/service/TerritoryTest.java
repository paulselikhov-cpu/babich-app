package com.platform.chat.features.systemLocation.service;

import com.platform.chat.domain.worldMap.MapLayout;
import com.platform.chat.domain.worldMap.MapLayoutCatalog;
import com.platform.chat.domain.worldMap.Place;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

class TerritoryTest {
    @Test
    void industrialPlotsUnlockOneAtATimeAndAcceptOrdinaryPermits() {
        var map = new MapLayoutCatalog(JsonMapper.builder().build());
        var industrial = map.layout().places().stream().filter(MapLayout.Plot::isIndustrial).toList();
        assertThat(industrial).hasSize(10);
        for (var plot : industrial) {
            var place = new Place(null, plot.key());
            assertThat(map.minimumLevel(place)).isEqualTo(Integer.parseInt(plot.address().substring(2)) + 1);
            assertThat(plot.reservedForSystem()).isFalse();
            assertThat(place.restricted(plot, 1L)).isTrue();
            place.configure(Place.Access.PRIVATE, 100, 1L);
            assertThat(place.restricted(plot, 1L)).isFalse();
            place.configure(Place.Access.PRIVATE, 100, 2L);
            assertThat(place.restricted(plot, 1L)).isTrue();
            place.configure(Place.Access.PUBLIC, 100, 2L);
            assertThat(place.getPermitHolderId()).isNull();
            assertThat(place.restricted(plot, 1L)).isFalse();
            assertThat(CitySystemLocationService.mintPrice(1) + place.getConstructionCost()).isEqualTo(1000);
            assertThat(CitySystemLocationService.mintPrice(2)).isEqualTo(2700);
        }
    }
}
