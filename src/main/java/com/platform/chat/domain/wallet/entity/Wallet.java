package com.platform.chat.domain.wallet.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

@Getter
@Entity
@Table(name = "wallets")
public class Wallet {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Setter
    @Column(nullable = false)
    private Long balance = 0L;

    @Enumerated(EnumType.STRING)
    @Column(name = "wallet_type", nullable = false, length = 30)
    private WalletType walletType;

    protected Wallet() {
    }

    public static Wallet userWallet() {
        return create(WalletType.USER_WALLET);
    }

    public static Wallet userWallet(long initialBalance) {
        Wallet wallet = create(WalletType.USER_WALLET);
        wallet.setBalance(initialBalance);
        return wallet;
    }

    public static Wallet locationWallet() {
        return create(WalletType.LOCATION_WALLET);
    }

    private static Wallet create(WalletType walletType) {
        Wallet wallet = new Wallet();
        wallet.walletType = walletType;
        return wallet;
    }
}
