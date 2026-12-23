package com.platform.chat.features.shop.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "shop_stock_lots", indexes = @Index(columnList = "item_id, id"))
public class StockLot {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "item_id", nullable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    private LocationItem item;

    @Setter
    @Column(nullable = false)
    private long quantity;

    @Column(name = "unit_cost", nullable = false)
    private long unitCost;

    public StockLot(LocationItem item, long quantity, long unitCost) {
        this.item = item;
        this.quantity = quantity;
        this.unitCost = unitCost;
    }
}
