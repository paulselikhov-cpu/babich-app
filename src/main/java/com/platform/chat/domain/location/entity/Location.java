package com.platform.chat.domain.location.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.platform.chat.domain.chatUser.entity.ChatUser;
import com.platform.chat.domain.city.entity.City;
import com.platform.chat.domain.location.enums.LocationType;
import com.platform.chat.domain.location.service.TaxWeek;
import com.platform.chat.domain.location.enums.SystemLocationCode;
import com.platform.chat.domain.room.entity.Room;
import com.platform.chat.domain.wallet.entity.Wallet;
import com.platform.chat.domain.wallet.entity.WalletType;
import com.platform.chat.domain.worldMap.Place;
import com.platform.chat.domain.worldMap.Unit;
import jakarta.persistence.*;
import lombok.Data;
import org.hibernate.annotations.ColumnDefault;
import java.time.LocalDateTime;
import java.time.Instant;
import java.util.List;

/** Локация города с уникальным в пределах города кодом. */
@Data
@Entity
@Table(
        name = "locations",
        indexes = @Index(name = "ix_locations_place", columnList = "place_id"),
        uniqueConstraints = @UniqueConstraint(
                name = "uq_locations_city_code",
                columnNames = {"city_id", "code"}
        )
)
public class Location {

    @JsonIgnore
    @lombok.EqualsAndHashCode.Exclude
    @lombok.ToString.Exclude
    @ElementCollection
    @CollectionTable(name = "location_upgrades", joinColumns = @JoinColumn(name = "location_id"),
            uniqueConstraints = @UniqueConstraint(columnNames = {"location_id", "upgrade_code"}))
    @Column(name = "upgrade_code", nullable = false)
    private java.util.Set<String> upgrades = new java.util.HashSet<>();

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /**
     * Шаблон из которого создана эта локация (только для пользовательских).
     * ManyToOne = много локаций создано из одного шаблона.
     */
    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "template_id")
    private LocationTemplate template;

    /**
     * Владелец локации. Делегирование директору сохраняет владельца.
     */
    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "owner_id")
    private ChatUser owner;

    /**
     * Город, в котором находится эта локация.
     * Каждая локация (и пользовательская, и системная) всегда привязана к городу.
     */
    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "city_id", nullable = false)
    private City city;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "place_id", nullable = false)
    private Place place;

    @JsonIgnore
    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "unit_id", unique = true)
    private Unit unit;

    /**
     * Название локации.
     * Пользовательские — владелец придумывает сам.
     * Системные — задаются системой (например "Мэрия", "Банк").
     */
    @Column(nullable = false, length = 100)
    private String name;

    /**
     * Описание локации.
     */
    @Column(columnDefinition = "TEXT")
    private String description;

    /**
     * Код локации — то, что определяет конкретную локацию.
     *
     * <p>Уникален в пределах города: {@code UNIQUE (city_id, code)}.
     * Город работает как «сервер» в онлайн-игре — у каждого города своя
     * «Площадь Ленина», и персонаж подключён ровно к одному городу.
     * Поэтому код резолвится только внутри города текущего персонажа.</p>
     *
     * <p>У системных локаций — одна из констант {@link com.platform.chat.domain.location.enums.SystemLocationCode}
     * (задаётся сидером). У пользовательских — код, придуманный игроком при
     * создании (латиница, заглавные, цифры и «_»).</p>
     */
    @Column(name = "code", nullable = false, length = 50)
    private String code;

    /**
     * Тип локации (классификация {@link LocationType}: SYSTEM / DEFAULT / BUSINESS).
     * Конкретная разновидность задаётся полем {@link #code}.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "type", length = 30)
    private LocationType type;

    @Column(name = "is_open", nullable = false)
    private boolean open = true;

    @Column(name = "opened_at")
    private Instant openedAt;

    @ColumnDefault("1")
    @Column(name = "location_level", nullable = false)
    private int locationLevel = 1;

    @ColumnDefault("1")
    @Column(name = "appearance_level", nullable = false)
    private int appearanceLevel = 1;

    @ColumnDefault("0")
    @Column(name = "employee_workstations", nullable = false)
    private int employeeWorkstations;

    @ColumnDefault("10")
    @Column(name = "tax_rate", nullable = false)
    private int taxRate = 10;

    @ColumnDefault("10")
    @Column(name = "tax_period_rate", nullable = false)
    private int taxPeriodRate = 10;

    @Column(name = "tax_period_start")
    private Instant taxPeriodStart;

    @Column(name = "tax_next_at")
    private Instant taxNextAt;

    /**
     * Кошелёк локации.
     */
    @JsonIgnore
    @OneToOne(fetch = FetchType.LAZY, optional = false, cascade = CascadeType.PERSIST)
    @JoinColumn(name = "wallet_id", nullable = false, unique = true)
    private Wallet wallet;

    public void setWallet(Wallet wallet) {
        if (wallet != null && wallet.getWalletType() != WalletType.LOCATION_WALLET) {
            throw new IllegalArgumentException("Для локации требуется кошелёк типа LOCATION_WALLET");
        }
        this.wallet = wallet;
    }

    /**
     * Идентификатор группировки, владеющей локацией. Без FK на {@link Gang}
     * (минимальная заготовка) — целостность на стороне сервиса.
     * При появлении полноценной модели Gang — перевести на связь.
     */
    @Column(name = "gang_id")
    private Long gangId;

    /**
     * Уникальный код для приглашения (только для пользовательских локаций).
     */
    @Column(name = "invite_code", unique = true, length = 20)
    private String inviteCode;

    /**
     * Публичная или приватная локация (только для пользовательских).
     * true = видна всем в списке публичных локаций.
     * false = только по прямой ссылке-приглашению.
     */
    @Column(name = "is_public")
    private Boolean isPublic = true;

    /**
     * Когда была создана локация.
     */
    @Column(name = "created_at")
    private LocalDateTime createdAt;

    /**
     * Список комнат этой локации.
     */
    @JsonIgnore
    @OneToMany(mappedBy = "location", cascade = CascadeType.ALL, fetch = FetchType.LAZY)
    private List<Room> rooms;

    /**
     * Список участников локации.
     */
    @JsonIgnore
    @OneToMany(mappedBy = "location", cascade = CascadeType.ALL, fetch = FetchType.LAZY)
    private List<LocationUser> users;

    public boolean subjectToTax() {
        return type == LocationType.BUSINESS || (type == LocationType.SYSTEM
                && !SystemLocationCode.CITY_HALL.equals(code));
    }

    @PrePersist
    public void prePersist() {
        this.createdAt = LocalDateTime.now();
        if (open && subjectToTax()) {
            taxPeriodStart = openedAt == null ? Instant.now() : openedAt;
            taxNextAt = TaxWeek.nextStart(taxPeriodStart);
        }
    }
}
