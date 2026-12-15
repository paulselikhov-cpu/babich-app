package com.platform.chat.domain.worldMap;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "world_buildings", uniqueConstraints = @UniqueConstraint(columnNames = {"id", "place_id"}))
public class Building {
    public enum Mode { DIRECT, DIRECTORY }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "place_id", nullable = false, unique = true)
    private Place place;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Mode mode;

    @Column(nullable = false)
    private int floors;

    @Column(name = "owner_id")
    private Long ownerId;

    public Building(Place place, Mode mode, int floors, Long ownerId) {
        this.place = place;
        this.mode = mode;
        this.floors = floors;
        this.ownerId = ownerId;
    }
}
