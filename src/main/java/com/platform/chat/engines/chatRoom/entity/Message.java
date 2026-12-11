package com.platform.chat.engines.chatRoom.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;

import com.platform.chat.engines.chatRoom.enums.MessageType;

import com.platform.chat.domain.chatUser.entity.ChatUser;
import com.platform.chat.domain.room.entity.Room;

import jakarta.persistence.*;
import lombok.Data;
import java.time.LocalDateTime;

/**
 * Сообщение в комнате чата.
 * Сохраняется в БД только если Room.storeHistory = true.
 * Если storeHistory = false — сообщение летит только через WebSocket
 * и нигде не хранится.
 *
 * Индексы по room_id и created_at критичны для производительности —
 * при загрузке истории чата всегда запрашиваем по комнате + сортируем по времени.
 */
@Data
@Entity
@Table(name = "messages",
        uniqueConstraints = @UniqueConstraint(name = "uq_message_attempt", columnNames = {"character_id", "room_id", "client_message_id"}),
        indexes = {
                // индекс для быстрой загрузки истории комнаты
                @Index(name = "idx_messages_room_created",
                        columnList = "room_id, created_at")
        }
)
public class Message {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /**
     * Комната в которой отправлено сообщение.
     */
    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "room_id", nullable = false)
    private Room room;

    /**
     * Персонаж который отправил сообщение.
     * null = системное сообщение (юзер вошёл/вышел).
     */
    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "character_id")
    private ChatUser character;

    /**
     * Текст сообщения.
     * TEXT в PostgreSQL = без ограничения длины.
     */
    @Column(nullable = false, columnDefinition = "TEXT")
    private String content;

    /**
     * Тип сообщения:
     * CHAT = обычное текстовое сообщение
     * ACTION = действие персонажа (/me идёт на кухню)
     * SYSTEM = системное (Иван вошёл в комнату)
     */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private MessageType type = MessageType.CHAT;

    /**
     * Мягкое удаление (soft delete).
     * true = сообщение удалено, но запись в БД остаётся.
     * Вместо текста показываем "Сообщение удалено".
     * Это лучше чем физическое удаление — сохраняется история,
     * можно восстановить если нужно.
     */
    @Column(name = "is_deleted", nullable = false)
    private Boolean isDeleted = false;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    /**
     * Сообщение, на которое отвечают (reply). Self-reference на ту же таблицу.
     * null = обычное сообщение без реплая.
     * Специально НЕ делаю @OneToMany обратную связь — она не нужна и
     * только добавит риск случайной ленивой загрузки цепочки реплаев.
     */
    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "reply_to_id")
    private Message replyTo;

    @Column(name = "client_message_id")
    private java.util.UUID clientMessageId;

    @PrePersist
    public void prePersist() {
        this.createdAt = LocalDateTime.now();
    }
}