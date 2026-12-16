package com.platform.chat.domain.worldMap;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "world_entrances", indexes = @Index(name = "ix_world_entrances_place", columnList = "place_id"), uniqueConstraints = {
        @UniqueConstraint(columnNames = {"building_id", "entrance_number"}),
        @UniqueConstraint(columnNames = {"id", "place_id"})
})
public class Entrance {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OnDelete(action = OnDeleteAction.CASCADE)
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "building_id", nullable = false)
    private Building building;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "place_id", nullable = false)
    private Place place;

    @Column(name = "entrance_number", nullable = false)
    private int number;

    public Entrance(Building building, int number) {
        this.building = building;
        this.place = building.getPlace();
        this.number = number;
    }
}
