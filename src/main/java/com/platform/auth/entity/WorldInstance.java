package com.platform.auth.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.UUID;

@Entity
@Table(name = "world_instance")
public class WorldInstance {
    @Id
    private Integer id;

    @Column(nullable = false)
    private UUID worldId;

    @Column(nullable = false, columnDefinition = "bigint default 0")
    private long realtimeRevision;
}
