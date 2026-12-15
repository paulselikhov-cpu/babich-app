package com.platform.chat.engines.chatRoom.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "app_presence", indexes = {
        @Index(columnList = "expires_at"),
        @Index(columnList = "character_id,expires_at")
})
public class AppPresence {
    @Id
    @Column(name = "session_id", length = 80)
    private String sessionId;

    @Column(name = "character_id")
    private Long characterId;

    @Column(name = "registration_id")
    private UUID registrationId;

    @Column(nullable = false)
    private long sequence;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(nullable = false)
    private boolean closed;

    public void renew(Long characterId, UUID registrationId, long sequence, Instant expiresAt) {
        this.characterId = characterId;
        this.registrationId = registrationId;
        this.sequence = sequence;
        this.expiresAt = expiresAt;
    }

    public void close(Instant now) {
        closed = true;
        expiresAt = now;
    }

    public void detachCharacter() {
        characterId = null;
    }
}
