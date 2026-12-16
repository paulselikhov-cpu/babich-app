package com.platform.chat.domain.city.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.platform.chat.domain.location.entity.Location;
import jakarta.persistence.*;
import lombok.Data;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.annotations.ColumnDefault;
import java.time.Instant;
import java.util.List;

/**
 * Город — географическая зона с системными и пользовательскими локациями.
 * Каждый персонаж живет в определенном городе.
 * В городе есть системные места (мэрия, банк, полиция и т.д.) и
 * пользовательские локации (жильё, созданное игроками).
 */
@Data
@Entity
@Table(name = "cities")
public class City {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /**
     * Название города.
     * Например: "Центральный", "Спальный", "Промышленный"
     */
    @Column(nullable = false, length = 100)
    private String name;

    /**
     * Описание города — атмосфера, особенности
     */
    @Column(columnDefinition = "TEXT")
    private String description;

    /**
     * Уникальный код города для URL и идентификации
     */
    @Column(unique = true, nullable = false, length = 50)
    private String code;

    @Column(name = "city_xp", nullable = false)
    private Long cityXp = 0L;

    @Column(name = "city_level", nullable = false)
    private Integer cityLevel = 1;

    @ColumnDefault("0")
    @Column(name = "map_version", nullable = false)
    private long mapVersion;

    @Column(name = "mayor_activity_updated_at")
    private Instant mayorActivityUpdatedAt;

    @Column(name = "mayor_activity_percent", nullable = false)
    private Double mayorActivityPercent = 100.0;

    @Column(name = "mayor_taxes_collected_at")
    private Instant mayorTaxesCollectedAt;

    @Column(name = "mayor_news_published_at")
    private Instant mayorNewsPublishedAt;

    @Column(name = "mayor_bread_distributed_at")
    private Instant mayorBreadDistributedAt;

    /**
     * Системные локации города (мэрия, банк, полиция и т.д.).
     *
     * <p>{@code mappedBy} сам по себе только связывает коллекцию с FK
     * {@code locations.city_id} и вернул бы ВСЕ локации города, включая
     * пользовательские. Реальный фильтр даёт {@link SQLRestriction}: коллекция
     * содержит только {@code type = 'SYSTEM'}. Ограничение применяется и к
     * {@code LEFT JOIN FETCH d.systemLocations} в {@code CityRepository}.</p>
     */
    @JsonIgnore
    @OneToMany(mappedBy = "city", cascade = CascadeType.ALL, fetch = FetchType.LAZY)
    @SQLRestriction("type = 'SYSTEM'")
    private List<Location> systemLocations;
}
