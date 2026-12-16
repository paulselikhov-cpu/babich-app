package com.platform.chat.features.cityNews.entity;

import com.platform.chat.domain.chatUser.enums.CivicRole;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.Data;

import java.time.Instant;

@Data
@Entity
@Table(name = "city_news", indexes = {
        @Index(name = "idx_city_news_feed", columnList = "city_id, created_at, id")
})
public class CityNews {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "city_id", nullable = false)
    private Long cityId;

    @Column(name = "author_character_id", nullable = false)
    private Long authorCharacterId;

    @Column(name = "author_name", nullable = false, length = 255)
    private String authorName;

    @Enumerated(EnumType.STRING)
    @Column(name = "author_civic_role", nullable = false, length = 32)
    private CivicRole authorCivicRole;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String content;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
}
