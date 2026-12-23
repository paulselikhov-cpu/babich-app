package com.platform.chat.engines.economy.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import java.time.Instant;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "economy_wallet_movements", indexes = {
        @Index(columnList = "wallet_id, id"), @Index(columnList = "wallet_id, occurred_at")},
        uniqueConstraints = @UniqueConstraint(columnNames = {"operation_id", "wallet_id"}))
public class WalletMovement {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "operation_id", nullable = false)
    private EconomyOperation operation;

    // Movement history survives closure of the wallet.
    @Column(name = "wallet_id", nullable = false)
    private Long walletId;

    private Long counterpartyWalletId;

    @Column(nullable = false)
    private long amount;

    @Column(nullable = false)
    private long balanceAfter;

    @Column(name = "occurred_at", nullable = false)
    private Instant occurredAt;

    @Column(name = "taxable_profit", nullable = false)
    private long taxableProfit;

    public WalletMovement(EconomyOperation operation, Long walletId, Long counterpartyWalletId,
                          long amount, long balanceAfter, long taxableProfit) {
        this.operation = operation;
        this.walletId = walletId;
        this.counterpartyWalletId = counterpartyWalletId;
        this.amount = amount;
        this.balanceAfter = balanceAfter;
        this.occurredAt = operation.getOccurredAt();
        this.taxableProfit = taxableProfit;
    }
}
