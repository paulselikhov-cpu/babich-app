package com.platform.chat.features.shop.service;

import com.platform.chat.features.shop.entity.LocationItem;
import java.util.*;

final class ShelfLayout {
    static final int STEP = 10;
    static final int MAX = 100;
    static final long COST = 1000;

    private final Set<String> upgrades;
    private final Map<Long, Integer> slots = new LinkedHashMap<>();

    ShelfLayout(Set<String> upgrades, List<LocationItem> items) {
        this.upgrades = upgrades;
        int purchased = purchasedCount(items.size());
        // Preserve the original ID order for shops created before slot selection.
        for (var item : items) {
            long id = item.getCatalogItem().getId();
            for (int slot = 1; slot <= purchased; slot++) {
                if (upgrades.contains(placement(slot, id))) slots.put(id, slot);
            }
        }
        int next = 1;
        for (var item : items) {
            long id = item.getCatalogItem().getId();
            if (slots.containsKey(id)) continue;
            while (slots.containsValue(next)) next++;
            slots.put(id, next++);
        }
    }

    int purchasedCount(int installed) {
        while (upgrades.contains("shelf:" + (installed + 1))) installed++;
        return installed;
    }

    int slot(long id) {
        return slots.getOrDefault(id, 0);
    }

    private String placement(int slot, long id) {
        return "placement:" + slot + ":" + id;
    }

    void place(int slot, long id, Long previous) {
        slots.forEach((product, position) -> {
            upgrades.add("product:" + product);
            if (!product.equals(previous)) upgrades.add(placement(position, product));
        });
        if (previous != null) upgrades.remove(placement(slot, previous));
        upgrades.add(placement(slot, id));
    }

    int capacity(int slot) {
        int capacity = STEP;
        while (capacity < MAX && upgrades.contains("capacity:" + slot + ":" + (capacity + STEP))) capacity += STEP;
        return capacity;
    }

    void expand(int slot, int target, long cost) {
        if (slot < 1 || slot > purchasedCount(slots.size()) || target > MAX
                || target != capacity(slot) + STEP || cost != COST) {
            throw new IllegalArgumentException("Проверьте вместимость и стоимость расширения");
        }
        upgrades.add("capacity:" + slot + ":" + target);
    }
}
