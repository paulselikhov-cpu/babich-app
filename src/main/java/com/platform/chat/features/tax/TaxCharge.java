package com.platform.chat.features.tax;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import java.time.Instant;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "tax_charges", uniqueConstraints = @UniqueConstraint(columnNames = {"location_id", "period"}),
        indexes = @Index(columnList = "city_id, due_at"))
class TaxCharge {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "location_id", nullable = false)
    private Long locationId;

    @Column(name = "city_id", nullable = false)
    private Long cityId;

    @Column(nullable = false)
    private Instant period;

    @Column(name = "due_at", nullable = false)
    private Instant dueAt;

    @Column(nullable = false)
    private long amount;

    TaxCharge(Long locationId, Long cityId, Instant period, Instant dueAt, long amount) {
        this.locationId = locationId;
        this.cityId = cityId;
        this.period = period;
        this.dueAt = dueAt;
        this.amount = amount;
    }
}
