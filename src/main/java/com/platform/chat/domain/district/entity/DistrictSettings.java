package com.platform.chat.domain.district.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.Data;

/**
 * Настройки района (редактируются админом через панель настроек).
 * <p>
 * Значения являются «активными» — не имеют отдельного уровня дефолтов в конфиге:
 * если админ ещё ничего не менял, поля содержат значения по умолчанию,
 * которые проставляются при создании строки.
 * </p>
 * <p>Группы: election_* — выборы мэра, recall_* — обжалование/переизбрание,
 * расширение района — открытие системных локаций, магазинные налоги, складское пополнение
 * и выдача хлеба. Recall-поля доступны админке, но пока не используются
 * бэкендом.</p>
 */
@Data
@Entity
@Table(name = "district_settings")
public class DistrictSettings {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @JsonIgnore
    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "district_id", nullable = false, unique = true)
    private District district;

    // === Выборы мэра ===
    @Column(name = "election_duration_hours", nullable = false)
    private int electionDurationHours = 24;

    @Column(name = "election_alive_window_days", nullable = false)
    private int electionAliveWindowDays = 2;

    @Column(name = "election_quorum_percent", nullable = false)
    private int electionQuorumPercent = 50;

    @Column(name = "election_max_candidates", nullable = false)
    private int electionMaxCandidates = 5;

    // === Обжалование мэра / переизбрание (запланировано) ===
    @Column(name = "recall_duration_hours", nullable = false)
    private int recallDurationHours = 24;

    @Column(name = "recall_alive_window_days", nullable = false)
    private int recallAliveWindowDays = 2;

    @Column(name = "recall_quorum_percent", nullable = false)
    private int recallQuorumPercent = 50;

    // === Расширение района ===
    @Column(name = "shop_unlock_cost", nullable = false)
    private long shopUnlockCost = 3000;

    @Column(name = "shop_tax_percent", nullable = false)
    private int shopTaxPercent = 10;

    @Column(name = "shop_tax_cooldown_hours", nullable = false)
    private int shopTaxCooldownHours = 24;

    @Column(name = "warehouse_unlock_cost", nullable = false)
    private long warehouseUnlockCost = 5000;

    @Column(name = "warehouse_unlock_required_level", nullable = false)
    private int warehouseUnlockRequiredLevel = 2;

    @Column(name = "warehouse_restock_batch_size", nullable = false)
    private int warehouseRestockBatchSize = 10;

    @Column(name = "warehouse_restock_cost_percent", nullable = false)
    private int warehouseRestockCostPercent = 70;

    @Column(name = "bread_reward_quantity", nullable = false)
    private int breadRewardQuantity = 5;

    @Column(name = "bread_reward_xp", nullable = false)
    private int breadRewardXp = 3;

    @Column(name = "bread_reward_activity_percent", nullable = false)
    private int breadRewardActivityPercent = 2;

    @Column(name = "bread_cooldown_hours", nullable = false)
    private int breadCooldownHours = 24;
}
