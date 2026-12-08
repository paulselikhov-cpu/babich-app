package com.platform.chat.features.mayorEngine.entity;

import com.platform.chat.features.mayorEngine.enums.DistrictTaskObjective;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Data;

@Data
@Entity
@Table(
        name = "district_task_templates",
        uniqueConstraints = @UniqueConstraint(
                name = "uq_district_task_template_level_code",
                columnNames = {"level_number", "code"}
        )
)
public class DistrictTaskTemplate {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "level_number", nullable = false)
    private Integer levelNumber;

    @Column(nullable = false, length = 50)
    private String code;

    @Column(nullable = false, length = 120)
    private String title;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String description;

    @Column(nullable = false)
    private boolean mandatory;

    @Enumerated(EnumType.STRING)
    @Column(name = "objective_type", nullable = false, length = 40)
    private DistrictTaskObjective objectiveType;

    @Column(name = "target_count", nullable = false)
    private Integer targetCount;

    @Column(name = "reward_xp", nullable = false)
    private Long rewardXp;

    @Column(nullable = false)
    private boolean repeatable;
}
