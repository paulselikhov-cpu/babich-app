package com.platform.chat.features.shop.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Entity
@Inheritance(strategy = InheritanceType.JOINED)
@DiscriminatorColumn(name = "item_type", discriminatorType = DiscriminatorType.STRING, length = 30)
@Table(name = "catalog_items", uniqueConstraints = @UniqueConstraint(
        name = "uq_catalog_items_code",
        columnNames = "code"
))
public abstract class CatalogItem {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 50)
    private String code;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(nullable = false, length = 2048)
    private String image;

    @Column(name = "base_price", nullable = false)
    private long basePrice;

    public abstract CatalogItemType getType();
}
