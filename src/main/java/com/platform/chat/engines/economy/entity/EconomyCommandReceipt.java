package com.platform.chat.engines.economy.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.util.UUID;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "economy_command_receipts",
        uniqueConstraints = @UniqueConstraint(columnNames = {"character_id", "request_id"}))
public class EconomyCommandReceipt {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "character_id", nullable = false)
    private Long characterId;

    @Column(name = "request_id", nullable = false)
    private UUID requestId;

    @Column(nullable = false, columnDefinition = "text")
    private String fingerprint;

    @Column(nullable = false, columnDefinition = "text")
    private String response;

    public EconomyCommandReceipt(Long characterId, UUID requestId, String fingerprint, String response) {
        this.characterId = characterId;
        this.requestId = requestId;
        this.fingerprint = fingerprint;
        this.response = response;
    }
}
