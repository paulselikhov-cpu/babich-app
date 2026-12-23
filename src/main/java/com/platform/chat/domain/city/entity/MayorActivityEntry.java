package com.platform.chat.domain.city.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Entity
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "mayor_activity_entries", indexes = @Index(columnList = "city_id, term_start, occurred_at"))
public class MayorActivityEntry {
    public enum Kind {
        EMPLOYEE_TAP(5), MAYOR_TAP(5), APPLICATION_DECISION(20), DEVELOPMENT(20);

        private final int halfPoints;

        Kind(int halfPoints) {
            this.halfPoints = halfPoints;
        }
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "city_id", nullable = false)
    private Long cityId;

    @Column(name = "term_start", nullable = false)
    private Instant termStart;

    @Column(name = "occurred_at", nullable = false)
    private Instant occurredAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Kind kind;

    @Column(nullable = false)
    private int halfPoints;

    public MayorActivityEntry(Long cityId, Instant termStart, Instant occurredAt, Kind kind) {
        this.cityId = cityId;
        this.termStart = termStart;
        this.occurredAt = occurredAt;
        this.kind = kind;
        this.halfPoints = kind.halfPoints;
    }
}
