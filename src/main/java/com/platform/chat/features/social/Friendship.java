package com.platform.chat.features.social;

import com.platform.chat.domain.chatUser.entity.ChatUser;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "friendships", uniqueConstraints = @UniqueConstraint(columnNames = {"first_id", "second_id"}),
        indexes = @Index(columnList = "second_id,accepted"),
        check = @CheckConstraint(constraint = "first_id < second_id AND initiator_id IN (first_id, second_id)"))
class Friendship {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "first_id", nullable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    private ChatUser first;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "second_id", nullable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    private ChatUser second;

    @Column(name = "initiator_id", nullable = false)
    private Long initiatorId;

    @Column(nullable = false)
    private boolean accepted;

    Friendship(ChatUser first, ChatUser second, long initiatorId) {
        this.first = first;
        this.second = second;
        this.initiatorId = initiatorId;
    }

    void accept() {
        accepted = true;
    }
}
