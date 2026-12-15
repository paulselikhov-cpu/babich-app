package com.platform.chat.features.worldTravel;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

import java.util.Objects;
import java.util.UUID;

@Entity
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "visit_commands", uniqueConstraints = @UniqueConstraint(columnNames = {"character_id", "request_id"}))
class VisitCommand {
    enum Kind { ENTRANCE, LOCATION, EXIT }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "character_id", nullable = false)
    private Long characterId;

    @Column(name = "request_id", nullable = false)
    private UUID requestId;

    @Column(nullable = false)
    private long expectedVersion;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Kind kind;

    private Long targetId;

    VisitCommand(Long characterId, UUID requestId, long expectedVersion, Kind kind, Long targetId) {
        this.characterId = characterId;
        this.requestId = requestId;
        this.expectedVersion = expectedVersion;
        this.kind = kind;
        this.targetId = targetId;
    }

    boolean matches(long version, Kind kind, Long targetId) {
        return version == expectedVersion && kind == this.kind && Objects.equals(targetId, this.targetId);
    }
}
