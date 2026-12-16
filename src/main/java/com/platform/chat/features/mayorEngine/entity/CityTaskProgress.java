package com.platform.chat.features.mayorEngine.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Data;

import java.time.Instant;

@Data
@Entity
@Table(
        name = "city_task_progress",
        uniqueConstraints = @UniqueConstraint(
                name = "uq_city_task_progress_cycle",
                columnNames = {"city_id", "task_template_id", "cycle_number"}
        )
)
public class CityTaskProgress {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "city_id", nullable = false)
    private Long cityId;

    @Column(name = "task_template_id", nullable = false)
    private Long taskTemplateId;

    @Column(name = "cycle_number", nullable = false)
    private Integer cycleNumber;

    @Column(nullable = false)
    private Long progress = 0L;

    @Column(name = "completed_at")
    private Instant completedAt;
}
