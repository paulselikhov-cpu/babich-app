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

    public enum Access { PUBLIC, PRIVATE }

    @Enumerated(EnumType.STRING)
    private Access constructionAccess;
    private Long permitHolderId;
    private Integer levelOverride;

    @Column(nullable = false, columnDefinition = "bigint default 0")
    private long constructionCost;

    @Version
    @Column(nullable = false, columnDefinition = "bigint default 0")
    private long revision;

    public Access access(MapLayout.Plot plot) {
        if (constructionAccess != null) return constructionAccess;
        return plot.isIndustrial() ? Access.PRIVATE : Access.PUBLIC;
    }

    public boolean restricted(MapLayout.Plot plot, Long characterId) {
        return access(plot) == Access.PRIVATE && !characterId.equals(permitHolderId);
    }

    public void configure(Access access, long cost, Long holder) {
        constructionAccess = access;
        constructionCost = cost;
        permitHolderId = access == Access.PRIVATE ? holder : null;
    }

    public Place(City city, String layoutKey) {
        this.city = city;
        this.layoutKey = layoutKey;
    }
}
