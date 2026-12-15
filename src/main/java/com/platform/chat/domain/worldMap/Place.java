package com.platform.chat.domain.worldMap;

import com.platform.chat.domain.district.entity.District;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@Entity
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "world_places", uniqueConstraints = {
        @UniqueConstraint(columnNames = {"district_id", "layout_key"}),
        @UniqueConstraint(columnNames = {"district_id", "id"})
})
public class Place {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "district_id", nullable = false)
    private District district;

    @Column(name = "layout_key", nullable = false, length = 64)
    private String layoutKey;

    public Place(District district, String layoutKey) {
        this.district = district;
        this.layoutKey = layoutKey;
    }
}
