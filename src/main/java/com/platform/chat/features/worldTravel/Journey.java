package com.platform.chat.features.worldTravel;

import com.platform.chat.domain.chatUser.entity.ChatUser;
import com.platform.chat.domain.worldMap.Place;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "world_journeys", uniqueConstraints = @UniqueConstraint(columnNames = {"character_id", "request_id"}))
class Journey {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "character_id", nullable = false)
    private ChatUser character;

    @Column(name = "request_id", nullable = false)
    private UUID requestId;

    @Column(nullable = false)
    private long fromVersion;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "target_place_id", nullable = false)
    private Place target;

    @Column(nullable = false)
    private int layoutVersion;

    @Column(nullable = false)
    private Instant startedAt;

    @Column(nullable = false)
    private Instant arrivesAt;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false)
    private List<RoadRouter.RoutePoint> path;

    Journey(ChatUser character, UUID requestId, long fromVersion, Place target, int layoutVersion,
            Instant startedAt, Instant arrivesAt, List<RoadRouter.RoutePoint> path) {
        this.character = character;
        this.requestId = requestId;
        this.fromVersion = fromVersion;
        this.target = target;
        this.layoutVersion = layoutVersion;
        this.startedAt = startedAt;
        this.arrivesAt = arrivesAt;
        this.path = path;
    }
}
