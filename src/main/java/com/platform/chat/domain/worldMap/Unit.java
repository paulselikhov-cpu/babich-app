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
@Table(name = "world_units", uniqueConstraints = {
        @UniqueConstraint(columnNames = {"building_id", "unit_number"}),
        @UniqueConstraint(columnNames = {"id", "place_id"})
})
public class Unit {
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

    @Column(name = "unit_number", nullable = false)
    private int number;

    @Column(nullable = false)
    private boolean listed;

    public Unit(Building building, int number, boolean listed) {
        this.building = building;
        this.place = building.getPlace();
        this.number = number;
        this.listed = listed;
    }

    public void listForPurchase(boolean value) {
        listed = value;
    }
}
