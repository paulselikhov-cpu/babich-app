package com.platform.chat.features.mayorEngine.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Data;

import java.time.Instant;

@Data
@Entity
@Table(name = "mayor_application_actions")
public class MayorApplicationAction {

    @Id
    @Column(name = "application_id")
    private Long applicationId;

    @Column(name = "district_id", nullable = false)
    private Long districtId;

    @Column(name = "mayor_character_id", nullable = false)
    private Long mayorCharacterId;

    @Column(name = "processed_at", nullable = false)
    private Instant processedAt;
}
