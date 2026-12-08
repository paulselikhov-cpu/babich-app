package com.platform.chat.domain.district.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

/**
 * Покупаемая системная инфраструктура района; {@code active} управляет её
 * доступностью, а текущий ответственный хранится в системной {@code Location}.
 */
@Getter
@Setter
@Entity
@Table(
        name = "district_facilities",
        uniqueConstraints = @UniqueConstraint(
                name = "uq_district_facilities_district_type",
                columnNames = {"district_id", "facility_type"}
        )
)
public class DistrictFacility {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "district_id", nullable = false)
    private District district;

    @Enumerated(EnumType.STRING)
    @Column(name = "facility_type", nullable = false, length = 30)
    private DistrictFacilityType facilityType;

    @Column(name = "is_active", nullable = false)
    private boolean active;

    @Column(name = "purchased_at", nullable = false)
    private Instant purchasedAt;
}
