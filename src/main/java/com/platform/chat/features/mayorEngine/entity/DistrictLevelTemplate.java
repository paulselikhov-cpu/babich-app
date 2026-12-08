package com.platform.chat.features.mayorEngine.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Data;

@Data
@Entity
@Table(name = "district_level_templates")
public class DistrictLevelTemplate {

    @Id
    @Column(name = "level_number")
    private Integer levelNumber;

    @Column(name = "xp_threshold", nullable = false)
    private Long xpThreshold;

    @Column(name = "upgrade_cost", nullable = false)
    private Long upgradeCost;

    @Column(name = "mayor_features", nullable = false, columnDefinition = "TEXT")
    private String mayorFeatures;
}
