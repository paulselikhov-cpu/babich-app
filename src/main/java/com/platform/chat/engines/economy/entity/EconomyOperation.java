package com.platform.chat.engines.economy.entity;

import com.platform.chat.engines.transactionLog.enums.CoinUpdateReason;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "economy_operations", indexes = @Index(columnList = "city_id, occurred_at"))
public class EconomyOperation {
    @Id
    private UUID id;

    @Column(name = "city_id", nullable = false)
    private Long cityId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private CoinUpdateReason reason;

    private Long objectId;

    @Column(nullable = false)
    private int ruleVersion;

    @Column(name = "occurred_at", nullable = false)
    private Instant occurredAt;

    public EconomyOperation(Long cityId, CoinUpdateReason reason, Long objectId, Instant occurredAt) {
        this.id = UUID.randomUUID();
        this.cityId = cityId;
        this.reason = reason;
        this.objectId = objectId;
        this.ruleVersion = 1;
        this.occurredAt = occurredAt;
    }
}
