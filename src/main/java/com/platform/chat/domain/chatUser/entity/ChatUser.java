package com.platform.chat.domain.chatUser.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.platform.chat.domain.location.entity.Location;
import com.platform.chat.domain.location.entity.LocationUser;
import com.platform.chat.domain.chatUser.enums.ChatRole;
import com.platform.chat.domain.chatUser.enums.CivicRole;
import com.platform.chat.domain.chatUser.enums.Profession;
import com.platform.chat.domain.wallet.entity.Wallet;
import com.platform.chat.domain.wallet.entity.WalletType;
import jakarta.persistence.*;
import lombok.Data;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Персонаж чата — независимая сущность, не наследующая User.
 * Один User может иметь несколько ChatUser (по одному на город).
 * Связь с User — через поле userId.
 */
@Data
@Entity
@Table(name = "chat_users", uniqueConstraints = {
    @UniqueConstraint(columnNames = {"character_name", "city_id"},
        name = "uq_chat_user_character_name_city"),
    @UniqueConstraint(columnNames = {"user_id", "city_id"},
        name = "uq_chat_user_user_city")
})
public class ChatUser {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /**
     * Ссылка на владельца (User).
     */
    @Column(name = "user_id", nullable = false)
    private Long userId;

    /**
     * Имя персонажа в игре — отличается от username.
     * Уникально в рамках города (в разных городах могут быть одинаковые имена).
     */
    @Column(name = "character_name", nullable = false)
    private String characterName;

    /**
     * Username владельца (из User) — продублировано для WS-уведомлений,
     * чтобы не делать JOIN каждый раз при отправке сообщения.
     */
    @Column(nullable = false)
    private String username;

    /**
     * Город к которому привязан персонаж.
     * Один User = максимум один персонаж в одном городе.
     */
    @Column(name = "city_id", nullable = false)
    private Long cityId;

    /**
     * Глобальная роль персонажа на локации.
     */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ChatRole role = ChatRole.USER;

    /**
     * Cоциальная роль персонажа на всей платформе.
     */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private CivicRole civicRole = CivicRole.CITIZEN;

    /**
     * Рейтинг персонажа.
     */
    @Column(nullable = false)
    private Integer rating = 0;

    /**
     * Игровой кошелёк персонажа.
     */
    @JsonIgnore
    @OneToOne(fetch = FetchType.EAGER, optional = false, cascade = CascadeType.PERSIST)
    @JoinColumn(name = "wallet_id", nullable = false, unique = true)
    private Wallet wallet;

    public void setWallet(Wallet wallet) {
        if (wallet != null && wallet.getWalletType() != WalletType.USER_WALLET) {
            throw new IllegalArgumentException("Для персонажа требуется кошелёк типа USER_WALLET");
        }
        this.wallet = wallet;
    }

    /**
     * Баланс для совместимости REST-представления персонажа.
     */
    @Transient
    public Long getCoinBalance() {
        return wallet == null ? 0L : wallet.getBalance();
    }

    // Поля профиля персонажа
    private String gender;
    private Double weight;
    private Double height;

    @Column(name = "bad_habits")
    private String badHabits;

    @Column(name = "avatar_url")
    private String avatarUrl;

    /**
     * Когда персонаж последний раз был онлайн.
     */
    @Column(name = "last_seen")
    private LocalDateTime lastSeen;

    /**
     * Накопительный XP персонажа (личный прогресс).
     */
    @Column(name = "xp_user", nullable = false)
    private Long xpUser = 0L;

    /**
     * XP персонажа в группировке (личный прогресс).
     */
    @Column(name = "xp_gang", nullable = false)
    private Long xpGang = 0L;

    /**
     * Текущая энергия персонажа (0–100).
     */
    @Column(name = "energy", nullable = false)
    private Integer energy = 100;

    /**
     * Время последнего обновления энергии.
     */
    @Column(name = "energy_last_updated")
    private LocalDateTime energyLastUpdated;

    @Column(name = "last_work_at")
    private Instant lastWorkAt;

    @Column(name = "last_workstation_tap_at")
    private Instant lastWorkstationTapAt;

    @Column(name = "system_bread_purchase_date")
    private LocalDate systemBreadPurchaseDate;

    @Column(name = "system_bread_purchased", nullable = false)
    private int systemBreadPurchased;

    /**
     * Профессия персонажа.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "profession", nullable = false, length = 30)
    private Profession profession = Profession.DVORNIK;

    /**
     * Локации которыми владеет персонаж.
     * mappedBy указывает на поле owner в Location — @JoinColumn только на той стороне.
     */
    @JsonIgnore
    @OneToMany(mappedBy = "owner", fetch = FetchType.LAZY)
    private List<Location> ownedLocations;

    /**
     * Локации в которых состоит персонаж.
     * mappedBy указывает на поле character в LocationUser — @JoinColumn только на той стороне.
     */
    @JsonIgnore
    @OneToMany(mappedBy = "character", fetch = FetchType.LAZY)
    private List<LocationUser> locationMemberships;
}
