package com.platform.chat.features.worldPurchase;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.util.UUID;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "world_purchases", uniqueConstraints = @UniqueConstraint(columnNames = {"character_id", "request_id"}))
class PurchaseReceipt {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "character_id", nullable = false)
    private Long characterId;

    @Column(name = "request_id", nullable = false)
    private UUID requestId;

    @Column(nullable = false, length = 64)
    private String fingerprint;

    @Column(nullable = false)
    private Long placeId;

    private Long buildingId;
    private Long locationId;
    private String code;
    private long balance;

    PurchaseReceipt(Long characterId, UUID requestId, String fingerprint, Long placeId, Long buildingId,
                    Long locationId, String code, long balance) {
        this.characterId = characterId;
        this.requestId = requestId;
        this.fingerprint = fingerprint;
        this.placeId = placeId;
        this.buildingId = buildingId;
        this.locationId = locationId;
        this.code = code;
        this.balance = balance;
    }
}
