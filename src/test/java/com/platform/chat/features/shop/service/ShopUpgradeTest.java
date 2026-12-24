package com.platform.chat.features.shop.service;

import org.junit.jupiter.api.Test;
import java.util.List;

import static com.platform.chat.features.shop.service.ShopService.Upgrade.*;
import static org.assertj.core.api.Assertions.assertThat;

class ShopUpgradeTest {
    private ShopService.ShelfOverview store(int level, int purchased) {
        return new ShopService.ShelfOverview(level, List.of(1, 2, 3, 4, 5, 5), purchased, 50, 10, List.of(
                new ShopService.ShelfOption(1, "Bread", "", 3L, 3, 1, true, true, 0, 0, 1),
                new ShopService.ShelfOption(2, "Water", "", null, 8, ShopService.productLevel("water"), false, false, 0, 0, 1),
                new ShopService.ShelfOption(3, "Milk", "", null, 20, ShopService.productLevel("milk"), false, false, 0, 0, 1),
                new ShopService.ShelfOption(4, "Apple", "", null, 10, 2, true, false, 0, 0, 1)), List.of(), 1000);
    }

    @Test
    void expansionChargesEachStepAndStopsAtOneHundred() {
        var layout = new ShelfLayout(new java.util.HashSet<>(List.of("shelf:1")), List.of());
        assertThat(layout.capacity(1)).isEqualTo(10);
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class, () -> layout.expand(1, 20, 10));
        for (int n = 20; n <= 100; n += 10) layout.expand(1, n, 1000);
        assertThat(layout.capacity(1)).isEqualTo(100);
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class, () -> layout.expand(1, 110, 1000));
    }

    @Test
    void productsUnlockWithoutFreeShelfButCannotBeBoughtTwice() {
        var first = store(1, 1);
        assertThat(first.available(PRODUCT, 1)).isFalse();
        assertThat(first.available(PRODUCT, 2)).isTrue();
        assertThat(first.available(PRODUCT, 3)).isFalse();
        assertThat(store(3, 3).available(PRODUCT, 3)).isTrue();
        assertThat(store(3, 3).available(PRODUCT, 4)).isFalse();
        assertThat(store(5, 5).available(PRODUCT, 99)).isFalse();
    }

    @Test
    void shelvesRequireLevelAndSequentialPurchase() {
        assertThat(store(1, 0).available(SHELF, 1)).isTrue();
        assertThat(store(1, 1).available(SHELF, 2)).isFalse();
        assertThat(store(3, 1).available(SHELF, 3)).isFalse();
        assertThat(store(3, 1).available(SHELF, 2)).isTrue();
        assertThat(store(5, 5).available(SHELF, 6)).isTrue();
        assertThat(store(5, 6).available(SHELF, 7)).isFalse();
    }
}
