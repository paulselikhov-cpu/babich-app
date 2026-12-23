package com.platform.chat.features.shop.entity;

import com.platform.chat.domain.location.entity.Location;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

@Getter
@Setter
@Entity
@Table(name = "location_items", uniqueConstraints = @UniqueConstraint(
        name = "uq_location_items_location_catalog_item",
        columnNames = {"location_id", "catalog_item_id"}
))
public class LocationItem {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "location_id", nullable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    private Location location;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "catalog_item_id", nullable = false)
    private CatalogItem catalogItem;

    @Column(nullable = false)
    private Long price;

    @Column(nullable = false)
    private Long stock;
}
