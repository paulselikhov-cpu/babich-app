package com.platform.chat.features.shop.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Entity
@DiscriminatorValue("FOOD")
@PrimaryKeyJoinColumn(name = "id")
@Table(name = "food_details")
public class Food extends CatalogItem {
    @Enumerated(EnumType.STRING)
    @Column(name = "food_type", nullable = false, length = 30)
    private FoodType foodType;

    @Column(nullable = false)
    private Integer energy;

    @Override
    public CatalogItemType getType() {
        return CatalogItemType.FOOD;
    }
}
