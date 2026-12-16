package com.platform.chat.features.worldTravel;

import com.platform.chat.domain.chatUser.entity.ChatUser;
import com.platform.chat.domain.worldMap.Place;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "character_positions")
class CharacterPosition {
    @Id
    private Long characterId;

    @MapsId
    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "character_id")
    private ChatUser character;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "place_id", nullable = false)
    private Place place;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "journey_id", unique = true)
    private Journey journey;

    private Long entranceId;

    private Long locationId;

    private Long roomId;

    @Column(nullable = false)
    private long version;

    CharacterPosition(ChatUser character, Place place) {
        this.character = character;
        this.place = place;
    }

    void depart(Journey journey) {
        roomId = null;
        locationId = null;
        entranceId = null;
        this.journey = journey;
        version++;
    }

    void arrive() {
        place = journey.getTarget();
        journey = null;
        version++;
    }

    void enterCorridor(Long entranceId) {
        this.entranceId = entranceId;
        version++;
    }

    void enterLocation(Long locationId) {
        this.locationId = locationId;
        version++;
    }

    void exit() {
        if (locationId != null) {
            locationId = null;
            roomId = null;
        }
        else entranceId = null;
        version++;
    }

    void switchRoom(Long roomId) {
        this.roomId = roomId;
        version++;
    }
}
