package com.platform.chat.engines.chatRoom.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.platform.chat.domain.chatUser.entity.ChatUser;
import com.platform.chat.domain.location.entity.Location;
import com.platform.chat.domain.room.entity.Room;
import jakarta.persistence.*;
import lombok.Data;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;
import java.time.LocalDateTime;

/** Проекция активного визита. По одной записи на персонажа с живыми сессиями приложения. */
@Data
@Entity
@Table(name = "character_presence", indexes = {
        @Index(name = "ix_character_presence_location", columnList = "location_id"),
        @Index(name = "ix_character_presence_room", columnList = "room_id")
})
public class OnlineSession {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "character_id", nullable = false, unique = true) //зачем дублирование
    private Long characterId;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "character_id", insertable = false, updatable = false)
    private ChatUser character; //зачем дублирование

    @JsonIgnore
    @OnDelete(action = OnDeleteAction.CASCADE)
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "location_id", nullable = false)
    private Location location;

    @JsonIgnore
    @OnDelete(action = OnDeleteAction.SET_NULL)
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "room_id")
    private Room room;

    @Column(name = "entered_at")
    private LocalDateTime enteredAt;

    @PrePersist
    public void prePersist() {
        this.enteredAt = LocalDateTime.now();
    }
}
