package com.platform.chat.domain.location.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.platform.chat.domain.chatUser.entity.ChatUser;
import com.platform.chat.domain.location.enums.LocationUserRole;
import jakarta.persistence.*;
import lombok.Data;
import org.hibernate.annotations.ColumnDefault;
import java.time.LocalDateTime;

@Data
@Entity
@Table(name = "location_users",
        // составной первичный ключ: один персонаж не может быть
        // дважды в одной локации
        uniqueConstraints = {
            @UniqueConstraint(columnNames = {"location_id", "character_id"}),
            @UniqueConstraint(columnNames = {"location_id", "workstation"})
        }
)
public class LocationUser {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /**
     * Локация в которой состоит персонаж.
     */
    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "location_id", nullable = false)
    private Location location;

    /**
     * Персонаж который состоит в локации.
     */
    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "character_id", nullable = false)
    private ChatUser character;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private LocationUserRole role;

    private Integer workstation;

    @ColumnDefault("5")
    @Column(name = "salary_percent", nullable = false)
    private int salaryPercent = 5;

    /**
     * Когда персонаж вступил в локацию.
     */
    @Column(name = "joined_at")
    private LocalDateTime joinedAt;

    @PrePersist
    public void prePersist() {
        this.joinedAt = LocalDateTime.now();
    }
}
