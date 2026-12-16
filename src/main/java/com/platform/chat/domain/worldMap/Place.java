package com.platform.chat.domain.worldMap;

import com.platform.chat.domain.city.entity.City;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@Entity
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "world_places", uniqueConstraints = {
        @UniqueConstraint(columnNames = {"city_id", "layout_key"}),
        @UniqueConstraint(columnNames = {"city_id", "id"})
})
public class Place {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "city_id", nullable = false)
    private City city;

    @Column(name = "layout_key", nullable = false, length = 64)
    private String layoutKey;

    public Place(City city, String layoutKey) {
        this.city = city;
        this.layoutKey = layoutKey;
    }
}
