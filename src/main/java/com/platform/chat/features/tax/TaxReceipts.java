package com.platform.chat.features.tax;

import com.platform.chat.domain.wallet.entity.Wallet;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "city_tax_receipts")
class TaxReceipts {
    @Id
    @Column(name = "city_id")
    private Long cityId;

    @OneToOne(cascade = CascadeType.PERSIST, optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "wallet_id", nullable = false, unique = true)
    private Wallet wallet;

    TaxReceipts(Long cityId) {
        this.cityId = cityId;
        this.wallet = Wallet.locationWallet();
    }
}
